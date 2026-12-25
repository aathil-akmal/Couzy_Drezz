import {
  createBrowserRouter,
  Navigate,
  type RouteObject,
} from 'react-router-dom';
import { AccountShell } from '../components/layout/AccountShell';
import { LandingAuthNav } from '../components/layout/LandingAuthNav';
import { ChangePasswordPage } from '../features/auth/pages/ChangePasswordPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { ProfilePage } from '../features/auth/pages/ProfilePage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ResetPasswordPage } from '../features/auth/pages/ResetPasswordPage';
import { ROLE_ADMIN } from '../features/auth/model/types';
import { LandingPage } from '../features/catalog/pages/LandingPage';
import { NotFoundPage } from '../features/catalog/pages/NotFoundPage';
import { RequireAuth } from '../routes/RequireAuth';
import { RequireRole } from '../routes/RequireRole';
import { RootLayout } from '../routes/RootLayout';
import {
  AdminDashboardRoute,
  AdminShellRoute,
} from '../routes/AdminRouteElements';

export const routes: RouteObject[] = [
  {
    element: <RootLayout />,
    children: [
      {
        path: '/',
        element: <LandingPage headerAction={<LandingAuthNav />} />,
      },
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/reset-password', element: <ResetPasswordPage /> },
      {
        element: <RequireAuth />,
        children: [
          {
            element: <AccountShell />,
            children: [
              {
                path: '/account',
                element: <Navigate to="/account/profile" replace />,
              },
              { path: '/account/profile', element: <ProfilePage /> },
              { path: '/account/password', element: <ChangePasswordPage /> },
            ],
          },
        ],
      },
      {
        path: '/admin',
        element: <RequireRole role={ROLE_ADMIN} />,
        children: [
          {
            element: <AdminShellRoute />,
            children: [{ index: true, element: <AdminDashboardRoute /> }],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];

// Route definitions for the public, customer account and admin trees.
export const router = createBrowserRouter(routes);
