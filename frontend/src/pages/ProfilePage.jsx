import { useI18n } from '../i18n/I18nProvider'

/**
 * Conta e perfil do passageiro.
 * POR FAZER: esta página é só um marcador para a rota já existir.
 */
function ProfilePage() {
  const { t } = useI18n()
  return (
    <div className="main-content">
      <section className="placeholder-card">
        <p className="eyebrow">{t('profile.kicker')}</p>
        <h1>{t('profile.title')}</h1>
        <p>{t('profile.intro')}</p>
        <ul>
          <li>{t('profile.item1')}</li>
          <li>{t('profile.item2')}</li>
          <li>{t('profile.item3')}</li>
        </ul>
      </section>
    </div>
  )
}

export default ProfilePage
