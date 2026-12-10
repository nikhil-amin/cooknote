import { Route, Routes } from 'react-router';
import { RequireAnonymous } from './auth/RequireAnonymous';
import { RequireAuth } from './auth/RequireAuth';
import { AccountSettingsPage } from './features/account/AccountSettingsPage';
import { ChangePasswordPage } from './features/account/ChangePasswordPage';
import { DeleteAccountPage } from './features/account/DeleteAccountPage';
import { LandingPage } from './features/account/LandingPage';
import { LoginPage } from './features/auth/LoginPage';
import { RegistrationPage } from './features/auth/RegistrationPage';
import { NotFoundPage } from './features/common/NotFoundPage';
import { StatusPage } from './features/status/StatusPage';

/** Routes from contracts/ui-screens.md. */
export function App() {
  return (
    <Routes>
      <Route
        path="/"
        element={
          <RequireAuth>
            <LandingPage />
          </RequireAuth>
        }
      />
      <Route
        path="/login"
        element={
          <RequireAnonymous>
            <LoginPage />
          </RequireAnonymous>
        }
      />
      <Route
        path="/register"
        element={
          <RequireAnonymous>
            <RegistrationPage />
          </RequireAnonymous>
        }
      />
      <Route
        path="/account"
        element={
          <RequireAuth>
            <AccountSettingsPage />
          </RequireAuth>
        }
      />
      <Route
        path="/account/password"
        element={
          <RequireAuth>
            <ChangePasswordPage />
          </RequireAuth>
        }
      />
      <Route
        path="/account/delete"
        element={
          <RequireAuth>
            <DeleteAccountPage />
          </RequireAuth>
        }
      />
      <Route path="/status" element={<StatusPage />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  );
}
