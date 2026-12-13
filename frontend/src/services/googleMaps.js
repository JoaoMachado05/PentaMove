import { importLibrary, setOptions } from '@googlemaps/js-api-loader'

export const apiKey = import.meta.env.VITE_GOOGLE_MAPS_API_KEY?.trim()
export const mapId = import.meta.env.VITE_GOOGLE_MAPS_MAP_ID || 'DEMO_MAP_ID'
if (apiKey) setOptions({ key: apiKey, language: 'pt-PT', region: 'PT', v: 'quarterly' })
export { importLibrary }
