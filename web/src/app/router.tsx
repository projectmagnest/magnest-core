import { createBrowserRouter } from 'react-router';
import { ServerInfoPage } from '@/features/server-info';
import { NotFoundPage } from './NotFoundPage';

// One route per page. Feature pages are imported through the feature's index.ts.
export const router = createBrowserRouter([
  { path: '/', element: <ServerInfoPage /> },
  { path: '*', element: <NotFoundPage /> },
]);
