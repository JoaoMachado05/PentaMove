import { useI18n } from '../i18n/I18nProvider'

function StepIndicator() {
  const { t } = useI18n()
  return (
    <div className="step-indicator" aria-label={t('steps.label')}>
      <div className="step-item completed">
        <span className="step">✓</span>
        <span className="step-caption">{t('steps.reservation')}</span>
      </div>

      <span className="step-connector" />

      <div className="step-item current" aria-current="step">
        <span className="step">2</span>
        <span className="step-caption">{t('steps.payment')}</span>
      </div>

      <span className="step-connector" />

      <div className="step-item">
        <span className="step">3</span>
        <span className="step-caption">{t('steps.tickets')}</span>
      </div>
    </div>
  )
}

export default StepIndicator
