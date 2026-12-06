import { useEffect, useRef } from 'react';
import { Link } from 'react-router-dom';
import { track } from '../lib/analytics';
import WaitlistForm from '../components/WaitlistForm';

/**
 * The public landing page.
 *
 * Four ideas, one demo and one ask. The demo is the product, so the page does
 * not try to describe the app in detail — it says what Mutqin does, shows the
 * four stages, and puts the visitor in front of Al-Kawthar.
 */

const FEATURES = [
  {
    step: '01',
    title: 'Listen',
    body: 'Hear the ayah recited, one ayah at a time, so the sound is in your ear before you try it.',
  },
  {
    step: '02',
    title: 'Echo',
    body: 'Recite after the audio. Speech recognition follows what you say and marks the words it heard.',
  },
  {
    step: '03',
    title: 'Recall',
    body: 'Parts of the text hide. What is left is enough of a prompt to bring the rest back.',
  },
  {
    step: '04',
    title: 'Full Recall',
    body: 'The text disappears. You recite from memory, and Mutqin shows exactly what held.',
  },
];

export default function Home() {
  const featuresRef = useRef<HTMLElement | null>(null);

  // The brief asks for a `feature_view` event: record it once, when the
  // introduction is actually on screen rather than on page load.
  useEffect(() => {
    const node = featuresRef.current;
    if (!node || typeof IntersectionObserver === 'undefined') {
      track('feature_view', { section: 'features' });
      return;
    }
    let seen = false;
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting && !seen) {
            seen = true;
            track('feature_view', { section: 'features' });
            observer.disconnect();
          }
        }
      },
      { threshold: 0.35 },
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, []);

  return (
    <>
      <section className="home-hero">
        <div className="container home-hero-inner">
          <p className="eyebrow">Mutqin · coming soon</p>
          <h1>
            Memorise the Qur&rsquo;an,
            <br />
            one ayah at a time.
          </h1>
          <p className="home-lede">
            Listen, echo, recall, then recite from memory. A quiet companion for hifz — and a demo
            you can try right now with a short surah.
          </p>
          <div className="cta-row">
            <Link className="btn btn-primary" to="/demo">
              Try the demo
            </Link>
            <a className="btn btn-ghost" href="#waitlist">
              Join the waitlist
            </a>
          </div>
          <p className="tiny muted">About a minute · no account needed · microphone optional</p>
        </div>

        <div className="container home-ayah" aria-hidden="true">
          <p className="home-ayah-ar" lang="ar" dir="rtl">
            إِنَّآ أَعْطَيْنَٰكَ ٱلْكَوْثَرَ
          </p>
          <p className="tiny muted">Al-Kawthar · 108:1 · the demo surah</p>
        </div>
      </section>

      <section className="section home-features" ref={featuresRef} id="features">
        <div className="container">
          <div className="section-head">
            <p className="eyebrow">The method</p>
            <h2>Four stages, repeated until it holds.</h2>
          </div>
          <div className="feature-min-grid">
            {FEATURES.map((feature) => (
              <article className="feature-min" key={feature.title}>
                <span className="feature-step">{feature.step}</span>
                <h3>{feature.title}</h3>
                <p className="small muted">{feature.body}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="section home-demo-band">
        <div className="container home-demo-inner">
          <div>
            <p className="eyebrow">Experience it</p>
            <h2>The demo is the real thing.</h2>
            <p className="muted" style={{ marginTop: '0.8rem', maxWidth: '52ch' }}>
              Al-Kawthar, three ayat, the complete Deep Focus loop. Your recitation is transcribed
              and reviewed word by word, then discarded.
            </p>
          </div>
          <Link className="btn btn-primary" to="/demo">
            Start the demo
          </Link>
        </div>
      </section>

      <section className="section" id="waitlist">
        <div className="container waitlist-section">
          <div className="waitlist-copy">
            <p className="eyebrow">Waitlist</p>
            <h2>Be there when Mutqin launches.</h2>
            <p className="muted">
              One name, one email, one message when the app is ready to install. No account, no
              password, no payment.
            </p>
          </div>
          <div className="waitlist-card">
            <WaitlistForm source="page" />
          </div>
        </div>
      </section>
    </>
  );
}
