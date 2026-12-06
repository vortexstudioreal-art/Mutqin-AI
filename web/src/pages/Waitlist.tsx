import { Link } from 'react-router-dom';
import WaitlistForm from '../components/WaitlistForm';

/** The standalone waitlist page, for links that skip the demo. */
export default function Waitlist() {
  return (
    <section className="section waitlist-page">
      <div className="container waitlist-page-inner">
        <p className="eyebrow">Waitlist</p>
        <h1>Coming soon. Be among the first.</h1>
        <p className="muted">
          Leave your name and email and we will write once, when Mutqin is ready to install.
        </p>
        <div className="waitlist-card">
          <WaitlistForm source="page" />
        </div>
        <p className="tiny muted">
          Want to feel it first?{' '}
          <Link to="/demo">Take the one-minute demo</Link>.
        </p>
      </div>
    </section>
  );
}
