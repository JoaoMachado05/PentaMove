
function StepIndicator() {
  return (
    <div className="step-indicator" aria-label="Etapas da compra">
      <div className="step-item completed">
        <span className="step">✓</span>
        <span className="step-caption">Reserva</span>
      </div>

      <span className="step-connector" />

      <div className="step-item current" aria-current="step">
        <span className="step">2</span>
        <span className="step-caption">Pagamento</span>
      </div>

      <span className="step-connector" />

      <div className="step-item">
        <span className="step">3</span>
        <span className="step-caption">Bilhetes</span>
      </div>
    </div>
  )
}

export default StepIndicator
