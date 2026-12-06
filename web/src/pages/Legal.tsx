type Props = { kind: 'privacy' | 'terms' };

export default function Legal({ kind }: Props) {
  if (kind === 'privacy') {
    return (
      <section className="section-tight">
        <div className="container" style={{ maxWidth: 720 }}>
          <div className="page-head" style={{ paddingTop: 0 }}>
            <p className="eyebrow">Privacy</p>
            <h1 style={{ fontSize: 'clamp(1.7rem, 3.6vw, 2.4rem)', marginTop: '0.4rem' }}>
              What we collect, and why
            </h1>
            <p className="small muted" style={{ marginTop: '0.6rem' }}>
              Last updated 29 November 2026. Mutqin is pre-launch; this policy describes this website
              and the waitlist.
            </p>
          </div>

          <div className="card stack">
            <h2 style={{ fontSize: '1.15rem' }}>The waitlist</h2>
            <p className="small muted">
              Joining the waitlist stores your name, email address, the date you joined and your
              email preference. No account, password or payment is created. So that we know which
              channel brought you here, we also store the page you landed on, the referring page,
              any campaign parameters in the link, and a coarse device, browser, language and
              timezone. Administrator accounts exist for the site owner only and are not offered to
              the public.
            </p>

            <h2 style={{ fontSize: '1.15rem' }}>Your recitation recording</h2>
            <p className="small muted">
              The demo sends your recording to our server, which forwards it to a speech-to-text
              provider to produce a transcript. The audio is <strong>not stored</strong> by us and is
              discarded after the review. We keep the resulting numbers — passage, accuracy, how many
              words were heard — and not the transcript or the sound.
            </p>

            <h2 style={{ fontSize: '1.15rem' }}>Usage analytics</h2>
            <p className="small muted">
              We record interaction events (page views, the feature introduction, each demo stage,
              the waitlist form) in our own database, keyed by a random identifier stored in your
              browser. We do not use third-party advertising trackers and we do not sell data.
              Events include coarse device and browser category, language, timezone and the campaign
              parameters in the link you arrived through. We never record Qur'anic audio for
              analytics.
            </p>

            <h2 style={{ fontSize: '1.15rem' }}>What we do not collect</h2>
            <p className="small muted">
              No precise location, no contacts, no advertising identifiers and no payment details.
              No recordings and no transcripts are stored.
            </p>

            <h2 style={{ fontSize: '1.15rem' }}>Keeping and deleting it</h2>
            <p className="small muted">
              Waitlist data is kept until launch and while we contact you about it. Ask us to delete
              your row and we remove your name, email and attribution; anonymous event counts that
              no longer identify anyone may remain.
            </p>

            <h2 style={{ fontSize: '1.15rem' }}>Contact</h2>
            <p className="small muted">
              For access, correction or deletion, email <strong>privacy@mutqin.app</strong>. We aim to
              respond within 30 days.
            </p>
          </div>
        </div>
      </section>
    );
  }

  return (
    <section className="section-tight">
      <div className="container" style={{ maxWidth: 720 }}>
        <div className="page-head" style={{ paddingTop: 0 }}>
          <p className="eyebrow">Terms</p>
          <h1 style={{ fontSize: 'clamp(1.7rem, 3.6vw, 2.4rem)', marginTop: '0.4rem' }}>
            Early-access terms
          </h1>
          <p className="small muted" style={{ marginTop: '0.6rem' }}>
            Last updated 22 November 2026.
          </p>
        </div>

        <div className="card stack">
          <h2 style={{ fontSize: '1.15rem' }}>What the waitlist is</h2>
          <p className="small muted">
            The waitlist is a free place on the list for Mutqin's launch, plus the demo on this site.
            It is not a purchase and it does not guarantee a launch date, a specific feature set or a
            place in a limited beta.
          </p>

          <h2 style={{ fontSize: '1.15rem' }}>The demo is a review, not a ruling</h2>
          <p className="small muted">
            The recitation feedback is produced by automatic speech recognition compared against the
            mushaf text. It can be wrong, especially in a noisy room or with a weak microphone. It is
            not a Tajweed certification, not an ijazah, and not a substitute for a qualified teacher.
            Do not rely on it to correct your recitation without checking with a teacher.
          </p>

          <h2 style={{ fontSize: '1.15rem' }}>Fair use</h2>
          <p className="small muted">
            Use an address you control. We may refuse or remove a waitlist entry, or block a
            connection, that abuses the demo or attempts to overload the service.
          </p>

          <h2 style={{ fontSize: '1.15rem' }}>Recordings and conduct</h2>
          <p className="small muted">
            Only record your own voice, or a voice you have permission to record. Do not record
            anything unlawful or anyone who has not agreed.
          </p>

          <h2 style={{ fontSize: '1.15rem' }}>No payment</h2>
          <p className="small muted">
            Nothing is sold on this site and no payment is taken. The demo and the waitlist are free.
          </p>

          <h2 style={{ fontSize: '1.15rem' }}>Changes</h2>
          <p className="small muted">
            The service is under active development and may change or pause. If these terms change
            materially, we will say so on this page and, for account holders, by email.
          </p>

          <h2 style={{ fontSize: '1.15rem' }}>Contact</h2>
          <p className="small muted">
            Questions: <strong>hello@mutqin.app</strong>.
          </p>
        </div>
      </div>
    </section>
  );
}
