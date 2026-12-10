import { Route, Routes } from 'react-router';
import { RequireAnonymous } from './auth/RequireAnonymous';
import { RequireAuth } from './auth/RequireAuth';
import { SignedInLayout } from './components/SignedInLayout';
import { AccountSettingsPage } from './features/account/AccountSettingsPage';
import { ChangePasswordPage } from './features/account/ChangePasswordPage';
import { DeleteAccountPage } from './features/account/DeleteAccountPage';
import { LoginPage } from './features/auth/LoginPage';
import { RegistrationPage } from './features/auth/RegistrationPage';
import { NotFoundPage } from './features/common/NotFoundPage';
import { EditRecipePage } from './features/recipes/EditRecipePage';
import { MyRecipesPage } from './features/recipes/MyRecipesPage';
import { RecipeDetailsPage } from './features/recipes/RecipeDetailsPage';
import { StatusPage } from './features/status/StatusPage';
import { AddRecipePage } from './features/submissions/AddRecipePage';
import { ReviewPage } from './features/submissions/ReviewPage';
import { SubmissionPage } from './features/submissions/SubmissionPage';
import { SubmissionsPage } from './features/submissions/SubmissionsPage';

/** Routes from contracts/ui-screens.md. */
export function App() {
  return (
    <Routes>
      {/* Every signed-in screen shares the sign-in check and the navigation. */}
      <Route
        element={
          <RequireAuth>
            <SignedInLayout />
          </RequireAuth>
        }
      >
        <Route path="/" element={<MyRecipesPage />} />
        <Route path="/recipes/new" element={<AddRecipePage />} />
        <Route path="/recipes/:id" element={<RecipeDetailsPage />} />
        <Route path="/recipes/:id/edit" element={<EditRecipePage />} />
        <Route path="/submissions" element={<SubmissionsPage />} />
        <Route path="/submissions/:id" element={<SubmissionPage />} />
        <Route path="/submissions/:id/review" element={<ReviewPage />} />
        <Route path="/account" element={<AccountSettingsPage />} />
        <Route path="/account/password" element={<ChangePasswordPage />} />
        <Route path="/account/delete" element={<DeleteAccountPage />} />
      </Route>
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
      <Route path="/status" element={<StatusPage />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  );
}
