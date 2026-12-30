import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { useAuth } from './AuthContext'
import { loginPathFor } from './lib/authRedirect'
import AccountPage from './pages/AccountPage'
import AdminLayout from './pages/AdminLayout'
import AppointmentFormPage from './pages/AppointmentFormPage'
import AppointmentsPage from './pages/AppointmentsPage'
import ClientsPage from './pages/ClientsPage'
import HomePage from './pages/HomePage'
import LoginPage from './pages/LoginPage'
import PersonalAgendaPage from './pages/PersonalAgendaPage'
import ServicesPage from './pages/ServicesPage'
import WhatsAppConnectPage from './pages/WhatsAppConnectPage'

function ProtectedRoute({ children }) {
  const { isAuthenticated } = useAuth()
  const location = useLocation()
  if (!isAuthenticated) {
    const target = `${location.pathname}${location.search || ''}`
    return <Navigate to={loginPathFor(target)} replace />
  }
  return children
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route
        path="/"
        element={
          <ProtectedRoute>
            <AdminLayout />
          </ProtectedRoute>
        }
      >
        <Route index element={<HomePage />} />
        <Route path="agenda" element={<AppointmentsPage />} />
        <Route path="agenda/novo" element={<AppointmentFormPage />} />
        <Route path="agenda/:id/editar" element={<AppointmentFormPage />} />
        <Route path="agenda-pessoal" element={<PersonalAgendaPage />} />
        <Route path="agendamentos" element={<Navigate to="/agenda" replace />} />
        <Route path="clientes" element={<ClientsPage />} />
        <Route path="servicos" element={<ServicesPage />} />
        <Route path="conta" element={<AccountPage />} />
        <Route path="whatsapp" element={<WhatsAppConnectPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
