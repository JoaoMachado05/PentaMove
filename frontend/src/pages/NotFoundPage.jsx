import { Link } from 'react-router'
import { useI18n } from '../i18n/I18nProvider'

function NotFoundPage() {
  const { t } = useI18n()
  return (
    <div className="main-content">
      <section className="placeholder-card">
        <p className="eyebrow">{t('notFound.kicker')}</p>
        <h1>{t('notFound.title')}</h1>
        <p>{t('notFound.text')}</p>
        <Link className="placeholder-link" to="/">
          {t('notFound.back')}
        </Link>
      </section>
    </div>
  )
}

export default NotFoundPage
