/**
 * Bilhetes e viagens – área do passageiro depois da compra (UC 4.5 e UC 4.7).
 * POR FAZER: esta página é só um marcador para a rota já existir.
 * Endpoint já disponível: GET /api/reservations?passengerId=1 (ver docs/API.md).
 */
function TicketsPage() {
  return (
    <div className="main-content">
      <section className="placeholder-card">
        <p className="eyebrow">BILHETES E VIAGENS · POR FAZER</p>
        <h1>Os meus bilhetes</h1>
        <p>Aqui vão ficar:</p>
        <ul>
          <li>os bilhetes emitidos, com o QR code de cada troço;</li>
          <li>o histórico de viagens e o estado de cada uma;</li>
          <li>os detalhes de cada reserva.</li>
        </ul>
      </section>
    </div>
  )
}

export default TicketsPage
