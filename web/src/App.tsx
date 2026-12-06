import { useEffect, useRef } from 'react';
import { Link, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { isSupabaseConfigured } from './lib/supabase';
import { track } from './lib/analytics';
import Home from './pages/Home';
import Demo from './pages/Demo';
import Waitlist from './pages/Waitlist';
import Admin from './pages/Admin';
import Legal from './pages/Legal';

/**
 * Routing and the public chrome.
 *
 * The public site is deliberately three pages plus the legal text. `/admin` is
 * reachable only by knowing the URL — it is not in the navigation — and the
 * old account and free-recite routes are gone because the redesign has one
 * public path: understand, try the demo, join the waitlist.
 */

function PageTracker() {
  const { pathname } = useLocation();
  const started = useRef(Date.now());

  useEffect(() => {
    track('page_view', {
      dwell_seconds: Math.round((Date.now() - started.current) / 1000),
    });
    started.current = Date.now();
    window.scrollTo({ top: 0, behavior: 'instant' as ScrollBehavior });
  }, [pathname]);

  return null;
}

function Nav() {
  return (
    <header className="nav">
      <div className="container nav-inner">
        <Link to="/" className="brand">
          <img src="/brand/memmu.png" alt="" width={32} height={32} />
          Mutqin
        </Link>
        <nav className="nav-links" aria-label="Main">
          <a href="/#features">The method</a>
          <Link to="/demo">Demo</Link>
        </nav>
        <div className="nav-actions">
          <Link className="btn btn-primary btn-sm" to="/waitlist">
            Join the waitlist
          </Link>
        </div>
      </div>
    </header>
  );
}

function Footer() {
  return (
    <footer className="footer">
      <div className="container footer-grid">
        <div>
          <Link to="/" className="brand">
            <img src="/brand/memmu.png" alt="" width={28} height={28} />
            Mutqin
          </Link>
          <p className="tiny muted" style={{ marginTop: '0.6rem', maxWidth: '34ch' }}>
            A Quran memorisation companion. Coming to Android and iOS.
          </p>
        </div>
        <nav className="footer-links" aria-label="Footer">
          <Link to="/demo">Demo</Link>
          <Link to="/waitlist">Waitlist</Link>
          <Link to="/privacy">Privacy</Link>
          <Link to="/terms">Terms</Link>
        </nav>
      </div>
    </footer>
  );
}

export default function App() {
  return (
    <>
      {!isSupabaseConfigured && (
        <div className="setup-banner">
          Analytics and the admin dashboard need <code>VITE_SUPABASE_URL</code> and{' '}
          <code>VITE_SUPABASE_ANON_KEY</code>. The demo and the waitlist still run.
        </div>
      )}
      <PageTracker />
      <Nav />
      <main>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/demo" element={<Demo />} />
          <Route path="/waitlist" element={<Waitlist />} />
          {/* Legacy links from the previous site keep working. */}
          <Route path="/early-access" element={<Navigate to="/waitlist" replace />} />
          <Route path="/about" element={<Navigate to="/" replace />} />
          <Route path="/signin" element={<Navigate to="/admin" replace />} />
          <Route path="/admin" element={<Admin />} />
          <Route path="/privacy" element={<Legal kind="privacy" />} />
          <Route path="/terms" element={<Legal kind="terms" />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
      <Footer />
    </>
  );
}
