const operatorLogos = new Map([
  ['TUB', 'tub.png'],
  ['TUB_BRAGA', 'tub.png'],
  ['TRANSPORTES URBANOS DE BRAGA', 'tub.png'],
  ['CP', 'cp.webp'],
  ['GUIMABUS', 'guimabus.png'],
  ['TUBA', 'tuba.png'],
  ['TUBA_BCL', 'tuba.png'],
  ['MOBIAVE', 'mobiave.svg'],
  ['AVE', 'cimave.png'],
  ['AVE MOBILIDADE', 'cimave.png'],
  ['CAV_L1', 'cimcavado.png'],
  ['CAV_L2', 'cimcavado.png'],
  ['MOV CÁVADO', 'cimcavado.png'],
  ['TRANSDEV & AVIC CÁVADO', 'cimcavado.png'],
])

export function getOperatorLogo({ operator, operatorCode, mode }) {
  const code = operatorCode?.trim().toUpperCase()
  if (mode === 'A pé' || code === 'WALK') return null

  const file = operatorLogos.get(code) ?? operatorLogos.get(operator?.trim().toUpperCase())
  return file ? `/logos/${file}` : null
}
