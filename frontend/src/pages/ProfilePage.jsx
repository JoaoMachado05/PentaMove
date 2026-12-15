import { useState } from 'react'
import { createPortal } from 'react-dom'
import { useI18n } from '../i18n/I18nProvider'
import './ProfilePage.css'

export default function ProfilePage({ onClose }) {
  const { t } = useI18n()
  const [name] = useState('Ana')
  const [locality] = useState('Guimarães, Portugal')

  return createPortal(
    <div className="profile-overlay" onClick={onClose}>
      <section
        className="profile-popup"
        role="dialog"
        aria-modal="true"
        aria-labelledby="profile-title"
        onClick={(event) => event.stopPropagation()}
      >
        <button className="profile-close" type="button" aria-label={t('profile.close')} onClick={onClose}>
          ×
        </button>

        <div className="profile-heading">
          <span className="profile-eyebrow">{t('profile.popupKicker')}</span>
          <h2 id="profile-title">{t('profile.title')}</h2>
          <p>{t('profile.subtitle')}</p>
        </div>

        <div className="profile-card profile-card-readonly">
          <div className="profile-identity">
            <h3>{name}</h3>
            <p>{locality}</p>
          </div>
        </div>
      </section>
    </div>,
    document.body,
  )
}
