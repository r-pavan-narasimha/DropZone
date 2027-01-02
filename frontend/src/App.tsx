import { Routes, Route } from 'react-router-dom';
import { Shell } from './components/Shell';
import { LandingPage } from './pages/LandingPage';
import { EntryPage, ExpiredPage, MissingPage } from './pages/EntryPage';
import { RoomPage } from './pages/RoomPage';
import { StatusPage } from './pages/StatusPage';

export function App() {
  return (
    <Routes>
      <Route element={<Shell />}>
        <Route index element={<LandingPage />} />
        <Route path="create" element={<EntryPage key="create" create />} />
        <Route path="join" element={<EntryPage key="join" />} />
        <Route path="rooms/:id" element={<RoomPage />} />
        <Route path="expired" element={<ExpiredPage />} />
        <Route path="status" element={<StatusPage />} />
        <Route path="*" element={<MissingPage />} />
      </Route>
    </Routes>
  );
}
