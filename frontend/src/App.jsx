import { BrowserRouter, Route, Routes } from 'react-router'
import AppLayout from './layouts/AppLayout'
import HomePage from './pages/HomePage'
import LinesPage from './pages/LinesPage'
import CheckoutPage from './pages/CheckoutPage'
import TicketsPage from './pages/TicketsPage'
import ProfilePage from './pages/ProfilePage'
import NotFoundPage from './pages/NotFoundPage'

/**
 * Rotas da aplicação. Para acrescentar uma página:
 *   1. criar o ficheiro em src/pages/
 *   2. acrescentar aqui uma linha <Route path="..." element={<APagina />} />
 *   3. se for preciso, acrescentar o link no Header (src/components/Header.jsx)
 */
function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<AppLayout />}>
          <Route index element={<HomePage />} />
          <Route path="linhas" element={<LinesPage />} />
          <Route path="pagamento" element={<CheckoutPage />} />
          <Route path="bilhetes" element={<TicketsPage />} />
          <Route path="perfil" element={<ProfilePage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}

export default App
