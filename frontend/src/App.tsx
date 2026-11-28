import { BrowserRouter, Route, Routes } from 'react-router'
import { LandingPage } from './pages/LandingPage'
import { AuthProvider } from './auth/AuthContext'
import { ProtectedRoute, AnonymousRoute } from './auth/ProtectedRoute'
import { AppLayout } from './components/AppLayout'
import { LoginPage } from './pages/LoginPage'
import { RegisterPage } from './pages/RegisterPage'
import { AppHome } from './pages/AppHome'
import { SettingsPage } from './pages/SettingsPage'
import { PaymentsListPage } from './pages/PaymentsListPage'
import { PaymentDetailPage } from './pages/PaymentDetailPage'
import { LedgerPage } from './pages/LedgerPage'
import { RefundsListPage } from './pages/RefundsListPage'
import { PaymentLinksPage } from './pages/PaymentLinksPage'
import { RiskPage } from './pages/RiskPage'
import { DeveloperConsolePage } from './pages/DeveloperConsolePage'
import { CheckoutPage } from './pages/CheckoutPage'
import { PaymentLinkPage } from './pages/PaymentLinkPage'

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Routes>
          <Route path="/" element={<LandingPage />} />
          <Route
            path="/login"
            element={
              <AnonymousRoute>
                <LoginPage />
              </AnonymousRoute>
            }
          />
          <Route
            path="/register"
            element={
              <AnonymousRoute>
                <RegisterPage />
              </AnonymousRoute>
            }
          />
          <Route
            path="/app"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <AppHome />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/payments"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <PaymentsListPage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/payments/:id"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <PaymentDetailPage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/refunds"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <RefundsListPage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/links"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <PaymentLinksPage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/risk"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <RiskPage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/developers"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <DeveloperConsolePage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/ledger"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <LedgerPage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route
            path="/app/settings"
            element={
              <ProtectedRoute>
                <AppLayout>
                  <SettingsPage />
                </AppLayout>
              </ProtectedRoute>
            }
          />
          <Route path="/pay/:sessionId" element={<CheckoutPage />} />
          <Route path="/l/:slug" element={<PaymentLinkPage />} />
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  )
}
