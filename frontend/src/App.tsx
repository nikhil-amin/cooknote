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
import { AddRecipePage } from './features/submissions/AddRecipePage';
import { ReviewPage } from './features/submissions/ReviewPage';
import { SubmissionPage } from './features/submissions/SubmissionPage';
import { SubmissionsPage } from './features/submissions/SubmissionsPage';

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
      <Route
        path="/recipes/new"
        element={
          <RequireAuth>
            <AddRecipePage />
          </RequireAuth>
        }
      />
      <Route
        path="/submissions"
        element={
          <RequireAuth>
            <SubmissionsPage />
          </RequireAuth>
        }
      />
      <Route
        path="/submissions/:id"
        element={
          <RequireAuth>
            <SubmissionPage />
          </RequireAuth>
        }
      />
      <Route
        path="/submissions/:id/review"
        element={
          <RequireAuth>
            <ReviewPage />
          </RequireAuth>
        }
      />
      <Route path="/status" element={<StatusPage />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  );
}
