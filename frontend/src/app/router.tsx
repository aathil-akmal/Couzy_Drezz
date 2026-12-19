import { createBrowserRouter } from 'react-router-dom';
import { LandingPage } from '../features/catalog/pages/LandingPage';

// Route definitions for the public landing shell. Feature routes are added per phase.
export const router = createBrowserRouter([
  {
    path: '/',
    element: <LandingPage />,
  },
]);
