import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './App.jsx';
import { configureAuth } from './auth.js';
import { loadRuntimeConfig } from './runtimeConfig.js';
import './styles.css';

if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js');
  });
}

async function startApplication() {
  try {
    configureAuth(await loadRuntimeConfig());
    createRoot(document.getElementById('root')).render(<App />);
  } catch (error) {
    console.error('Unable to start Acorn because runtime OIDC configuration is unavailable.', error);
    createRoot(document.getElementById('root')).render(
      <main role="alert">
        Sign-in configuration is unavailable. Please contact your administrator.
      </main>,
    );
  }
}

startApplication();
