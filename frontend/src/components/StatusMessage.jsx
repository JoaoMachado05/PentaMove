
function StatusMessage({ message, type }) {
  if (!message) return null

  return (
    <div
      className={`status-message status-${type}`}
      role="status"
      aria-live="polite"
    >
      {message}
    </div>
  )
}

export default StatusMessage
