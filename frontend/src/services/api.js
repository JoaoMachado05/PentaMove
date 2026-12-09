// Ligação comum à API do backend.
// O endereço pode ser alterado com VITE_API_URL (ficheiro frontend/.env), por exemplo em Docker.
export const API_URL = import.meta.env.VITE_API_URL ?? 'http://localhost:8080/api'

// Enquanto não há login, a passageira é sempre a Ana (id 1 nos dados de demonstração).
export const CURRENT_PASSENGER_ID = 1

export async function requestApi(path, options = {}) {
  let response
  try {
    response = await fetch(`${API_URL}${path}`, {
      ...options,
      headers: {
        'Content-Type': 'application/json',
        ...options.headers,
      },
    })
  } catch {
    // O browser não chegou ao servidor (backend parado ou sem rede).
    throw new Error('Sem ligação ao servidor. Confirma que o backend está a correr.')
  }

  const data = await response.json().catch(() => null)

  if (!response.ok) {
    const error = new Error(data?.message || 'Ocorreu um erro ao comunicar com o servidor.')
    error.status = response.status
    error.code = data?.code // ex.: VIAGEM_DUPLICADA
    throw error
  }

  return data
}
