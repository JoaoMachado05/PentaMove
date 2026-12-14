
import { useState } from 'react'
import './ProfilePage.css'

export default function ProfilePage({ onClose }) {
  const [name] = useState('Ana')
  const [locality] = useState('Guimarães, Portugal')

  return (
    <div className="profile-overlay" onClick={onClose}>
      <section
        className="profile-popup"
        role="dialog"
        aria-modal="true"
        aria-labelledby="profile-title"
        onClick={(event) => event.stopPropagation()}
      >
        <button
          className="profile-close"
          type="button"
          aria-label="Fechar perfil"
          onClick={onClose}
        >
          ×
        </button>

        <div className="profile-heading">
          <span className="profile-eyebrow">PERFIL</span>
          <h2 id="profile-title">A minha conta</h2>
          <p>Consulta os teus dados pessoais.</p>
        </div>

        <div className="profile-card profile-card-readonly">
          <div className="profile-identity">
            <h3>{name}</h3>
            <p>{locality}</p>
          </div>
        </div>
      </section>
    </div>
  )
}
