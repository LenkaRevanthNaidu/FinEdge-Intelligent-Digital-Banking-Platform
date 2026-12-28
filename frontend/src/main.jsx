import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'
import { App } from './App.jsx'
import { SessionProvider } from './auth/SessionProvider.jsx'
import { Toasts } from './components/Toasts.jsx'
import '@fontsource-variable/anek-latin'
import './styles.css'

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <BrowserRouter>
      <SessionProvider>
        <Toasts><App /></Toasts>
      </SessionProvider>
    </BrowserRouter>
  </StrictMode>,
)
