import {
  createBrowserRouter,
  Navigate,
  type RouteObject,
} from 'react-router-dom';
import { AccountShell } from '../components/layout/AccountShell';
import { AddressBookPage } from '../features/account/pages/AddressBookPage';
import { ChangePasswordPage } from '../features/auth/pages/ChangePasswordPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { ProfilePage } from '../features/auth/pages/ProfilePage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ResetPasswordPage } from '../features/auth/pages/ResetPasswordPage';
import { ROLE_ADMIN } from '../features/auth/model/types';
import { CartPage } from '../features/cart/pages/CartPage';
import { LandingPage } from '../features/catalog/pages/LandingPage';
import {
  CategoryPage,
  ShopPage,
} from '../features/catalog/pages/CatalogListingPage';
import { NotFoundPage } from '../features/catalog/pages/NotFoundPage';
import { ProductDetailPage } from '../features/catalog/pages/ProductDetailPage';
import { CheckoutPage } from '../features/checkout/pages/CheckoutPage';
import { CheckoutResultPage } from '../features/checkout/pages/CheckoutResultPage';
import { FakeGatewayRoute } from '../features/checkout/pages/FakeGatewayPage';
import { OrderDetailPage } from '../features/orders/pages/OrderDetailPage';
import { OrdersPage } from '../features/orders/pages/OrdersPage';
import { RequireAuth } from '../routes/RequireAuth';
import { RequireRole } from '../routes/RequireRole';
import { RootLayout } from '../routes/RootLayout';
import {
  AdminAttributesRoute,
  AdminCategoriesRoute,
  AdminDashboardRoute,
  AdminInventoryRoute,
  AdminOrderDetailRoute,
  AdminOrdersRoute,
  AdminPaymentDetailRoute,
  AdminPaymentsRoute,
  AdminProductEditorRoute,
  AdminProductsRoute,
  AdminRefundDetailRoute,
  AdminRefundsRoute,
  AdminShellRoute,
} from '../routes/AdminRouteElements';

export const routes: RouteObject[] = [
  {
    element: <RootLayout />,
    children: [
      {
        path: '/',
        element: <LandingPage />,
      },
      { path: '/shop', element: <ShopPage /> },
      { path: '/category/:slug', element: <CategoryPage /> },
      { path: '/product/:slug', element: <ProductDetailPage /> },
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/reset-password', element: <ResetPasswordPage /> },
      {
        element: <RequireAuth />,
        children: [
          { path: '/cart', element: <CartPage /> },
          { path: '/checkout', element: <CheckoutPage /> },
          { path: '/checkout/result', element: <CheckoutResultPage /> },
          { path: '/fake-gateway', element: <FakeGatewayRoute /> },
          {
            element: <AccountShell />,
            children: [
              {
                path: '/account',
                element: <Navigate to="/account/profile" replace />,
              },
              { path: '/account/profile', element: <ProfilePage /> },
              { path: '/account/password', element: <ChangePasswordPage /> },
              { path: '/account/addresses', element: <AddressBookPage /> },
              { path: '/account/orders', element: <OrdersPage /> },
              {
                path: '/account/orders/:orderNumber',
                element: <OrderDetailPage />,
              },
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
            children: [
              { index: true, element: <AdminDashboardRoute /> },
              { path: 'products', element: <AdminProductsRoute /> },
              { path: 'products/new', element: <AdminProductEditorRoute /> },
              {
                path: 'products/:id/edit',
                element: <AdminProductEditorRoute />,
              },
              { path: 'categories', element: <AdminCategoriesRoute /> },
              { path: 'attributes', element: <AdminAttributesRoute /> },
              { path: 'inventory', element: <AdminInventoryRoute /> },
              { path: 'orders', element: <AdminOrdersRoute /> },
              {
                path: 'orders/:orderNumber',
                element: <AdminOrderDetailRoute />,
              },
              { path: 'payments', element: <AdminPaymentsRoute /> },
              {
                path: 'payments/:paymentId',
                element: <AdminPaymentDetailRoute />,
              },
              { path: 'refunds', element: <AdminRefundsRoute /> },
              {
                path: 'refunds/:refundId',
                element: <AdminRefundDetailRoute />,
              },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];

// Route definitions for the public, customer account and admin trees.
export const router = createBrowserRouter(routes);
