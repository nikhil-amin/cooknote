// The design system first, so each feature's own stylesheet (imported by its components) comes
// after it and can add layout on top.
import './styles/fonts.css';
import './styles/tokens.css';
import './styles/global.css';
import './styles/components.css';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router';
import { App } from './App.tsx';
import { AuthProvider } from './auth/AuthProvider.tsx';
import { WakingUpNotice } from './components/WakingUpNotice.tsx';

const rootElement = document.getElementById('root');
if (!rootElement) {
  throw new Error('Root element #root not found');
}

createRoot(rootElement).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <App />
      </AuthProvider>
      <WakingUpNotice />
    </BrowserRouter>
  </StrictMode>,
);
