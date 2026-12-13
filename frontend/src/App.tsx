import { Navigate, Route, Routes, useParams } from 'react-router';
import { RequireAnonymous } from './auth/RequireAnonymous';
import { RequireAuth } from './auth/RequireAuth';
import { OpenLayout } from './components/OpenLayout';
import { SignedInLayout } from './components/SignedInLayout';
import { AccountSettingsPage } from './features/account/AccountSettingsPage';
import { ChangePasswordPage } from './features/account/ChangePasswordPage';
import { DeleteAccountPage } from './features/account/DeleteAccountPage';
import { LoginPage } from './features/auth/LoginPage';
import { RegistrationPage } from './features/auth/RegistrationPage';
import { AdminDashboardPage } from './features/admin/AdminDashboardPage';
import { AdminLayout } from './features/admin/AdminLayout';
import { AdminSubmissionPage } from './features/admin/AdminSubmissionPage';
import { AdminSubmissionsPage } from './features/admin/AdminSubmissionsPage';
import { RequireAdmin } from './features/admin/RequireAdmin';
import { NotFoundPage } from './features/common/NotFoundPage';
import { ExplorePage } from './features/explore/ExplorePage';
import { PersonalProfilePage } from './features/profile/PersonalProfilePage';
import { PublicProfilePage } from './features/profile/PublicProfilePage';
import { EditRecipePage } from './features/recipes/EditRecipePage';
import { MyRecipesPage } from './features/recipes/MyRecipesPage';
import { RecipePage } from './features/recipes/RecipePage';
import { SavedPage } from './features/saved/SavedPage';
import { StatusPage } from './features/status/StatusPage';
import { AddRecipePage } from './features/submissions/AddRecipePage';
import { InReviewPage } from './features/submissions/InReviewPage';

/** An address from before feature 010: the entry is now on its In review page. */
function ToInReview() {
  const { id = '' } = useParams();
  return <Navigate to={`/in-review/${encodeURIComponent(id)}`} replace />;
}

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
        <Route path="/saved" element={<SavedPage />} />
        <Route path="/profile" element={<PersonalProfilePage />} />
        <Route path="/recipes/new" element={<AddRecipePage />} />
        <Route path="/recipes/:id/edit" element={<EditRecipePage />} />
        <Route path="/in-review/:id" element={<InReviewPage />} />
        <Route path="/submissions" element={<Navigate to="/" replace />} />
        <Route path="/submissions/:id" element={<ToInReview />} />
        <Route path="/submissions/:id/review" element={<ToInReview />} />
        <Route path="/account" element={<AccountSettingsPage />} />
        <Route path="/account/password" element={<ChangePasswordPage />} />
        <Route path="/account/delete" element={<DeleteAccountPage />} />
      </Route>
      {/* The admin area has its own frame; the server checks the role again (009 FR-004). */}
      <Route
        path="/admin"
        element={
          <RequireAdmin>
            <AdminLayout />
          </RequireAdmin>
        }
      >
        <Route index element={<AdminDashboardPage />} />
        <Route path="submissions" element={<AdminSubmissionsPage />} />
        <Route path="submissions/:id" element={<AdminSubmissionPage />} />
        <Route path="password" element={<ChangePasswordPage returnTo="/admin" />} />
      </Route>
      {/* Open to everyone; the frame depends on who is looking. */}
      <Route element={<OpenLayout />}>
        <Route path="/explore" element={<ExplorePage />} />
        <Route path="/cooks/:username" element={<PublicProfilePage />} />
        <Route path="/recipes/:id" element={<RecipePage />} />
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
