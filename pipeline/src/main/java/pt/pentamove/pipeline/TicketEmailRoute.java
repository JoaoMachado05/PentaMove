
package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.activation.DataHandler;
import jakarta.mail.util.ByteArrayDataSource;
import org.apache.camel.Exchange;
import org.apache.camel.attachment.AttachmentMessage;
import org.apache.camel.builder.RouteBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class TicketEmailRoute extends RouteBuilder {

    private static final Logger LOG =
            LoggerFactory.getLogger(TicketEmailRoute.class);

    private final PipelineConfig config;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public TicketEmailRoute(PipelineConfig config) {
        this.config = config;
    }

    @Override
    public void configure() {
        String host = requiredEnv("SMTP_HOST");
        String port = envOrDefault("SMTP_PORT", "587");
        String username = requiredEnv("SMTP_USERNAME");
        String password = requiredEnv("SMTP_PASSWORD");
        String from = requiredEnv("SMTP_FROM");

        String smtpUri = "smtp://" + host + ":" + port
                + "?username=" + encode(username)
                + "&password=" + encode(password)
                + "&from=" + encode(from)
                + "&mail.smtp.auth=true"
                + "&mail.smtp.starttls.enable=true"
                + "&mail.smtp.starttls.required=true";

        // Grupo fixo e "latest": na primeira vez não se reenviam emails de compras antigas;
        // depois o Kafka guarda a posição do grupo e não se perde nenhum evento enquanto o pipeline está parado.
        from("kafka:" + Topics.BILHETES_EMITIDOS
                + "?brokers=" + config.kafkaBrokers()
                + "&groupId=pentamove-envio-email"
                + "&autoOffsetReset=latest")
            .routeId("envio-email-bilhetes")
                .log("Evento de bilhetes recebido do Kafka.")
                .process(this::prepareEmail)
                .log("Email preparado; a tentar enviar por SMTP.")
                .to(smtpUri)
                .log("Email de bilhetes enviado com sucesso.");

        // Exceção do passo 7 do Cenário 1: a emissão falhou, a compra foi anulada e o valor devolvido.
        from("kafka:" + Topics.COMPRAS_ANULADAS
                + "?brokers=" + config.kafkaBrokers()
                + "&groupId=pentamove-envio-email-anulacoes"
                + "&autoOffsetReset=latest")
            .routeId("envio-email-compra-anulada")
                .log("Compra anulada recebida do Kafka.")
                .process(this::prepareCancellationEmail)
                .to(smtpUri)
                .log("Email de compra anulada enviado com sucesso.");
    }

    private void prepareCancellationEmail(Exchange exchange) throws Exception {
        String recipient = requiredEnv("TICKETS_DEMO_EMAIL");
        JsonNode event = objectMapper.readTree(exchange.getMessage().getBody(String.class));

        String html = """
                <html>
                <body style="font-family:Arial,sans-serif;color:#1f2937">
                  <h2>A tua compra PentaMove foi anulada</h2>
                  <p>Não foi possível emitir os bilhetes da viagem <b>%s → %s</b>.</p>
                  <p><b>Motivo:</b> %s</p>
                  <p>A reserva foi anulada e o valor de <b>%s %s</b> foi devolvido.</p>
                  <p>Podes pesquisar outra ligação na aplicação.</p>
                  <p>Equipa PentaMove</p>
                </body>
                </html>
                """.formatted(
                escapeHtml(text(event, "origin")),
                escapeHtml(text(event, "destination")),
                escapeHtml(text(event, "reason")),
                escapeHtml(text(event, "refundedAmount")),
                escapeHtml(text(event, "currency")));

        exchange.getMessage().setHeader("to", recipient);
        exchange.getMessage().setHeader("subject", "PentaMove — Compra anulada e valor devolvido");
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "text/html; charset=UTF-8");
        exchange.getMessage().setBody(html);

        LOG.info("Preparado email de compra anulada (reserva {}).", text(event, "reservationId"));
    }

    private void prepareEmail(Exchange exchange) throws Exception {
        String recipient = requiredEnv("TICKETS_DEMO_EMAIL");
        String payload = exchange.getMessage().getBody(String.class);
        JsonNode event = objectMapper.readTree(payload);
        JsonNode tickets = event.path("tickets");

        if (!tickets.isArray() || tickets.isEmpty()) {
            throw new IllegalArgumentException(
                    "O evento não contém bilhetes.");
        }

        StringBuilder html = new StringBuilder();
        html.append("""
                <html>
                <body style="font-family:Arial,sans-serif;color:#1f2937">
                  <h2>Os teus bilhetes PentaMove</h2>
                  <p>O teu pagamento foi processado e os bilhetes foram emitidos.</p>
                """);

        AttachmentMessage message =
                exchange.getMessage(AttachmentMessage.class);

        int index = 0;

        for (JsonNode ticket : tickets) {
            index++;

            String ticketId = text(ticket, "ticketId");
            String operator = text(ticket, "operator");
            String origin = text(ticket, "origin");
            String destination = text(ticket, "destination");
            String amount = text(ticket, "amount");
            String currency = text(ticket, "currency");
            String qrCode = text(ticket, "qrCode");

            html.append("<hr><h3>Bilhete ")
                    .append(index)
                    .append("</h3>")
                    .append("<p><b>Operador:</b> ")
                    .append(escapeHtml(operator))
                    .append("</p><p><b>Percurso:</b> ")
                    .append(escapeHtml(origin))
                    .append(" → ")
                    .append(escapeHtml(destination))
                    .append("</p><p><b>Preço:</b> ")
                    .append(escapeHtml(amount))
                    .append(" ")
                    .append(escapeHtml(currency))
                    .append("</p><p><b>Referência:</b> ")
                    .append(escapeHtml(ticketId))
                    .append("</p>");

            if (!qrCode.isBlank()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();

                var matrix = new QRCodeWriter().encode(
                        qrCode,
                        BarcodeFormat.QR_CODE,
                        300,
                        300
                );

                MatrixToImageWriter.writeToStream(
                        matrix, "PNG", output);

                String filename = "bilhete-" + index + ".png";

                ByteArrayDataSource dataSource =
                        new ByteArrayDataSource(
                                output.toByteArray(), "image/png");

                message.addAttachment(
                        filename, new DataHandler(dataSource));

                html.append("<p>O QR code deste bilhete segue em anexo: ")
                        .append(escapeHtml(filename))
                        .append(".</p>");
            } else {
                html.append("<p><b>Aviso:</b> Este bilhete não tem QR code.</p>");
            }
        }

        html.append("""
                  <hr>
                  <p>Guarda os QR codes e apresenta-os ao operador quando necessário.</p>
                  <p>Equipa PentaMove</p>
                </body>
                </html>
                """);

        exchange.getMessage().setHeader("to", recipient);
        exchange.getMessage().setHeader("subject", "PentaMove — Os teus bilhetes");
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "text/html; charset=UTF-8");
        exchange.getMessage().setBody(html.toString());

        LOG.info("Preparado email para a demonstração: {} bilhete(s).",
                tickets.size());
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull()
                ? "" : value.asText();
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Falta configurar a variável de ambiente " + name);
        }
        return value;
    }

    private static String envOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
