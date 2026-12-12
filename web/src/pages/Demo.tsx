import { useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { MAX_AUDIO_BYTES, MAX_AUDIO_LABEL } from '../../config/public';
import { passageById, type Passage } from '../data/passages';
import { isSpellingVariant, tokenize } from '../../worker/compare';
import { tajweedCuesForVerses, tajweedLessonLine } from '../lib/tajweed';
import { track } from '../lib/analytics';
import WaitlistForm from '../components/WaitlistForm';

/**
 * The interactive demo: Deep Focus on one short surah.
 *
 * It is the real learning loop, not a video: Listen plays the recitation ayah by
 * ayah, then Echo, Recall and Full Recall each record the visitor and send the
 * audio to the same ElevenLabs review engine the free recitation page used. The
 * audio is never stored; only the word verdicts and accuracy come back.
 *
 * While a visitor recites, the browser's speech recogniser streams interim
 * words, and the passage follows along: the word being recited is highlighted,
 * and in Recall and Full Recall the masked words reappear as they are read.
 * That live pass is only a guide — the review of the recording remains the
 * authority, and the demo still works in a browser with no recogniser.
 *
 * Al-Kawthar is three short ayat, which is the whole point: a visitor can finish
 * the complete method in about a minute.
 */

const SURAH = 108;
const SURAH_NAME = 'Al-Kawthar';
const AUDIO_BASE = 'https://everyayah.com/data/Alafasy_128kbps';
const MAX_MS = 45_000;
const MIN_MS = 700;

/**
 * How long the microphone request may stay unanswered.
 *
 * `getUserMedia` never settles when a permission prompt is left open, when the
 * browser is blocked at the OS level, or when another app holds the device. The
 * demo used to sit on "Recite now" with nothing happening, which reads as a
 * broken page rather than a blocked microphone.
 */
const MIC_TIMEOUT_MS = 15_000;

type Stage = 'listen' | 'echo' | 'recall' | 'full' | 'complete';
type RecState = 'idle' | 'recording' | 'reviewing';

type WordReview = {
  expected: string;
  heard: string | null;
  verdict: 'matched' | 'unclear' | 'not-heard';
  ayah: number;
  position: number;
};

type ReviewResponse = {
  status: 'ok';
  accuracy: number;
  matched: number;
  total: number;
  unevaluable: boolean;
  words: WordReview[];
  transcript: string;
  processingMs: number;
  model: string;
};

type DemoWord = { text: string; ayah: number; index: number };

const STAGES: { key: Stage; label: string; tip: string }[] = [
  { key: 'listen', label: 'Listen', tip: 'Listen to the recitation, one ayah at a time.' },
  { key: 'echo', label: 'Echo', tip: 'Now recite after the audio. Mutqin follows what it hears.' },
  { key: 'recall', label: 'Recall', tip: 'Try remembering the missing words.' },
  { key: 'full', label: 'Full Recall', tip: 'Now recite without looking at the text.' },
];

const STAGE_INDEX: Record<Stage, number> = {
  listen: 0,
  echo: 1,
  recall: 2,
  full: 3,
  complete: 4,
};

/**
 * What Memmu says at each step.
 *
 * The mascot already greets the visitor on the home page, so the demo keeps the
 * same voice: one short line naming the step, and one line saying what to press.
 * It never replaces the ustaz note; it only explains the exercise.
 */
const MEMU_LINES: Record<Stage, string> = {
  listen: 'Assalamu alaykum, I am Memmu. I will stay with you for all four steps. First, listen to the surah.',
  echo: 'Now say it back to me. I follow your voice, word by word, on the page.',
  recall: 'Some words are hidden now. Say the ayah and the words come back as you read.',
  full: 'Last step: say it from memory. Take your time. I wait until you stop.',
  complete: 'You finished all four steps. Well done.',
};

const MEMU_HINTS: Record<Stage, string> = {
  listen: 'Tap “Play Al-Kawthar” and listen to the three ayat.',
  echo: 'Tap the round button to record. Tap it again when you finish.',
  recall: 'The hidden words appear as you recite them. Say the whole ayah, not one word at a time.',
  full: 'There is no text to copy. If a word is missed, the ustaz will name it after the review.',
  complete: '',
};

const STAGE_EVENT: Partial<Record<Stage, string>> = {
  listen: 'listen_complete',
  echo: 'echo_complete',
  recall: 'recall_complete',
  full: 'full_recall_complete',
};

/** Minimal shape of the Web Speech API; it is still vendor-prefixed. */
type SpeechRecognitionLike = {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  start: () => void;
  abort: () => void;
  onresult:
    | ((event: {
        results: { length: number; [index: number]: { 0: { transcript: string } } };
      }) => void)
    | null;
  onerror: ((event: { error?: string }) => void) | null;
  onend: (() => void) | null;
};

const SpeechRecogniser: (new () => SpeechRecognitionLike) | undefined =
  typeof window === 'undefined'
    ? undefined
    : (
        window as unknown as {
          SpeechRecognition?: new () => SpeechRecognitionLike;
          webkitSpeechRecognition?: new () => SpeechRecognitionLike;
        }
      ).SpeechRecognition ??
      (
        window as unknown as {
          webkitSpeechRecognition?: new () => SpeechRecognitionLike;
        }
      ).webkitSpeechRecognition;

function flattenWords(passage: Passage): DemoWord[] {
  const words: DemoWord[] = [];
  for (const verse of passage.verses) {
    for (const text of verse.text.split(/\s+/).filter(Boolean)) {
      words.push({ text, ayah: verse.number, index: words.length });
    }
  }
  return words;
}

/**
 * Ask for the microphone, but do not wait on it forever.
 *
 * A permission that arrives after the timeout is not ours to keep: the stream is
 * stopped, so a notice is never left on screen with a live microphone behind it.
 */
function openMicrophone(): Promise<MediaStream> {
  const request = navigator.mediaDevices.getUserMedia({
    audio: { echoCancellation: true, noiseSuppression: true },
  });

  let timedOut = false;
  return new Promise<MediaStream>((resolve, reject) => {
    const timer = window.setTimeout(() => {
      timedOut = true;
      const error = new Error('mic_timeout');
      error.name = 'TimeoutError';
      reject(error);
      void request
        .then((late) => {
          late.getTracks().forEach((track) => track.stop());
        })
        .catch(() => {
          /* the rejection is already reported above */
        });
    }, MIC_TIMEOUT_MS);

    request.then(
      (stream) => {
        window.clearTimeout(timer);
        if (timedOut) {
          stream.getTracks().forEach((track) => track.stop());
          return;
        }
        resolve(stream);
      },
      (error) => {
        window.clearTimeout(timer);
        reject(error);
      },
    );
  });
}

function pickMimeType(): string | undefined {
  if (typeof MediaRecorder === 'undefined') return undefined;
  const options = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg;codecs=opus'];
  return options.find((type) => MediaRecorder.isTypeSupported(type));
}

function extensionFor(mime: string): string {
  if (mime.includes('mp4')) return 'm4a';
  if (mime.includes('ogg')) return 'ogg';
  return 'webm';
}

function verdictOf(result: ReviewResponse | null): 'strong' | 'review' | 'unevaluable' | null {
  if (!result) return null;
  if (result.unevaluable) return 'unevaluable';
  const missed = result.words.filter((w) => w.verdict === 'not-heard').length;
  return result.accuracy >= 90 && missed === 0 ? 'strong' : 'review';
}

/**
 * What a teacher would say about this attempt, in one short spoken note.
 *
 * The review knows which words were not heard; it does not know why. So the
 * note points at the words, and asks for one slow repeat, instead of grading
 * the recitation.
 *
 * A real teacher does not say the same sentence every time. Each part of the
 * note is chosen from a short list by the attempt number, so two attempts in a
 * row never sound identical, while the same attempt always reads the same way.
 * The same list is reused for every visitor: no model writes these words, so
 * the advice cannot drift away from what the review actually found.
 */
const USTAZ_UNCLEAR = [
  'I could not hear that clearly enough to follow. Move somewhere quieter, hold the phone closer, and try again.',
  'That was too faint for me to follow. Come a little closer to the microphone and say the surah again.',
  'I missed most of that. Find a quiet place, hold the phone near your mouth, and recite once more.',
  'That was hard to hear. Please try again in a quieter room, and a little slower.',
  'The recording was unclear at the start. Check the microphone is not covered, then try again.',
];

const USTAZ_COMPLETE = [
  'Masha Allah. Every word of Al-Kawthar was heard. Barakallahu feek — keep it close in your prayers.',
  'Masha Allah, every word reached me. Carry this surah into your prayers this week.',
  'That was complete, masha Allah. Recite it once more in salah and it will stay with you.',
  'All of it was heard. Well done — now let the words settle by praying with them.',
  'Clear and complete, masha Allah. Come back tomorrow and it will be easier still.',
];

const USTAZ_OPENERS = ['Good effort.', 'Close.', 'Nearly there.', 'Well tried.', 'Keep going.'];
const USTAZ_CLOSERS = [
  'Say each word slowly before you join them.',
  'Read it once slowly, then at your normal pace.',
  'Do not rush the endings; give every letter its sound.',
  'One ayah at a time is enough today.',
  'A slow second attempt is worth more than a fast one.',
];

function ustazNote(result: ReviewResponse, attempt: number): string {
  const pick = (lines: readonly string[], offset = 0): string =>
    lines[(attempt + offset) % lines.length];

  if (result.unevaluable) return pick(USTAZ_UNCLEAR);

  const missed = result.words.filter((w) => w.verdict === 'not-heard');
  const weak = result.words.filter((w) => w.verdict === 'unclear');
  if (missed.length === 0 && weak.length === 0) return pick(USTAZ_COMPLETE);

  const targets = (missed.length ? missed : weak).slice(0, 3);
  const named = targets.map((w) => `${w.expected} in ayah ${w.ayah}`).join('; ');
  const target = missed.length
    ? `Listen again to ${named}.`
    : `Those words were not clear: ${named}.`;
  return `${pick(USTAZ_OPENERS)} ${target} ${pick(USTAZ_CLOSERS, 2)}`;
}

function MicGlyph() {
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <path
        d="M12 3.75a3.25 3.25 0 0 0-3.25 3.25v5a3.25 3.25 0 0 0 6.5 0v-5A3.25 3.25 0 0 0 12 3.75Z"
        stroke="currentColor"
        strokeWidth="1.7"
      />
      <path
        d="M5.75 11.5v.75a6.25 6.25 0 0 0 12.5 0v-.75M12 18.5v2.25"
        stroke="currentColor"
        strokeWidth="1.7"
        strokeLinecap="round"
      />
    </svg>
  );
}

function AudioGlyph({ playing }: { playing: boolean }) {
  return playing ? (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
      <rect x="3" y="2" width="4" height="12" rx="1" fill="currentColor" />
      <rect x="9" y="2" width="4" height="12" rx="1" fill="currentColor" />
    </svg>
  ) : (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
      <path d="M4 2.6v10.8L13 8 4 2.6Z" fill="currentColor" />
    </svg>
  );
}

export default function Demo() {
  const passage = passageById('al-kawthar') as Passage;
  const words = useMemo(() => flattenWords(passage), [passage]);
  const wordKeys = useMemo(() => words.map((word) => tokenize(word.text)[0] ?? ''), [words]);

  const [stage, setStage] = useState<Stage>('listen');
  const [recState, setRecState] = useState<RecState>('idle');
  const [review, setReview] = useState<ReviewResponse | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [elapsed, setElapsed] = useState(0);
  const [liveIndex, setLiveIndex] = useState(-1);
  const [playingAyah, setPlayingAyah] = useState<number | null>(null);
  const [audioFailed, setAudioFailed] = useState(false);
  const [follow, setFollow] = useState(Boolean(SpeechRecogniser));
  /** The ustaz's spoken note, kept after the review moves on. */
  const [ustazLine, setUstazLine] = useState<string | null>(null);
  const [voiceBusy, setVoiceBusy] = useState(false);
  const [voiceFailed, setVoiceFailed] = useState(false);
  /** Memmu's step guide stays open until the visitor hides it. */
  const [guideOpen, setGuideOpen] = useState(true);

  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const streamRef = useRef<MediaStream | null>(null);
  const tickerRef = useRef<number | null>(null);
  const startedAtRef = useRef(0);
  const stageStartRef = useRef(Date.now());
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const voiceRef = useRef<HTMLAudioElement | null>(null);
  const liveRef = useRef<SpeechRecognitionLike | null>(null);
  const ayahRefs = useRef<Record<number, HTMLDivElement | null>>({});
  /**
   * How far through the passage the recogniser has already been followed.
   *
   * It must outlive one recognition session: Chrome ends the session at a
   * pause, and the next one starts its transcript again at the first word. A
   * cursor that reset with it would search for early words and never reach the
   * ayah being recited, which is why the highlight used to stop following.
   */
  const cursorRef = useRef(0);
  /** Counts reviewed attempts, so the ustaz does not repeat one sentence. */
  const attemptRef = useRef(0);
  /**
   * Identifies the microphone request in flight.
   *
   * A request can outlive the stage that asked for it: leave Echo while the
   * permission prompt is open and the answer — including the timeout — must not
   * touch the stage the visitor is now on.
   */
  const micRequestRef = useRef(0);

  const stageIndex = STAGE_INDEX[stage];
  const verdict = verdictOf(review);

  // `compare.ts` numbers `position` across the whole passage, not per ayah, so
  // the flat word list and the review line up index for index.
  const verdictByIndex = useMemo(() => {
    const map = new Map<number, WordReview>();
    for (const word of review?.words ?? []) map.set(word.position, word);
    return map;
  }, [review]);

  useEffect(() => {
    track('demo_start', { surah: SURAH, surah_name: SURAH_NAME, mode: 'deep_focus' });
    return () => {
      micRequestRef.current += 1;
      if (tickerRef.current) window.clearInterval(tickerRef.current);
      streamRef.current?.getTracks().forEach((track) => track.stop());
      audioRef.current?.pause();
      voiceRef.current?.pause();
      voiceRef.current = null;
      liveRef.current?.abort();
      liveRef.current = null;
    };
  }, []);

  // Entering a stage is its own event, so the dashboard can tell "started Echo"
  // from "finished Echo" — the difference is exactly where people leave.
  useEffect(() => {
    stageStartRef.current = Date.now();
    if (stage === 'echo') track('echo_start', { surah: SURAH });
    if (stage === 'recall') track('recall_start', { surah: SURAH });
    if (stage === 'full') track('full_recall_start', { surah: SURAH });
    if (stage === 'complete') {
      track('demo_complete', { surah: SURAH, surah_name: SURAH_NAME });
    }
  }, [stage]);

  /**
   * The ayah the visitor is reciting now.
   *
   * `liveIndex` is the last word heard, and the highlight marks that same word,
   * so the page scrolls to the ayah that holds it.
   */
  const liveAyah = useMemo(() => {
    if (liveIndex < 0 || words.length === 0) return null;
    return words[Math.min(liveIndex, words.length - 1)]?.ayah ?? null;
  }, [liveIndex, words]);

  useEffect(() => {
    if (recState !== 'recording' || liveAyah === null) return;
    ayahRefs.current[liveAyah]?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  }, [liveAyah, recState]);

  function stopTicker() {
    if (tickerRef.current) {
      window.clearInterval(tickerRef.current);
      tickerRef.current = null;
    }
  }

  function stopAudio() {
    audioRef.current?.pause();
    audioRef.current = null;
    setPlayingAyah(null);
  }

  /**
   * How far into the passage the latest heard words reach.
   *
   * The cursor lives across recognition sessions, so a transcript that starts
   * again at the first word still carries the highlight forward instead of
   * stalling on what was already recited. The window looks one word back, so a
   * repeated word does not count twice, and a few words ahead, so one dropped or
   * misheard word does not freeze the highlight for the rest of the surah. An
   * exact token beats a near miss anywhere in that window.
   */
  function advanceLive(heard: string[]): number {
    let cursor = cursorRef.current;
    let reached = -1;
    for (const token of heard) {
      if (!token) continue;
      const from = Math.max(0, cursor - 1);
      const limit = Math.min(wordKeys.length, cursor + 7);
      let exact = -1;
      let near = -1;
      for (let i = from; i < limit; i += 1) {
        if (wordKeys[i] === token) {
          exact = i;
          break;
        }
        if (near < 0 && isSpellingVariant(wordKeys[i], token)) near = i;
      }
      const hit = exact >= 0 ? exact : near;
      if (hit >= 0) {
        cursor = hit + 1;
        reached = Math.max(reached, hit);
      }
    }
    cursorRef.current = cursor;
    return reached;
  }

  function stopLive() {
    const recognition = liveRef.current;
    liveRef.current = null;
    try {
      recognition?.abort();
    } catch {
      /* already stopped */
    }
  }

  function startLive() {
    stopLive();
    if (!SpeechRecogniser) {
      setFollow(false);
      return;
    }
    setFollow(true);
    try {
      const recognition = new SpeechRecogniser();
      recognition.lang = 'ar-SA';
      recognition.continuous = true;
      recognition.interimResults = true;
      recognition.onresult = (event) => {
        const heard: string[] = [];
        for (let i = 0; i < event.results.length; i += 1) {
          heard.push(...tokenize(event.results[i]?.[0]?.transcript ?? ''));
        }
        const reached = advanceLive(heard);
        if (reached >= 0) setLiveIndex(reached);
      };
      recognition.onerror = (event) => {
        // `no-speech` is a normal pause, not a failure: the session ends and
        // `onend` restarts it. Anything else means the passage cannot follow.
        if (event?.error === 'no-speech' || event?.error === 'aborted') return;
        setFollow(false);
        liveRef.current = null;
      };
      recognition.onend = () => {
        // Chrome closes the session on a longer pause; keep following while the
        // microphone is still open.
        if (liveRef.current === recognition && recorderRef.current?.state === 'recording') {
          try {
            recognition.start();
          } catch {
            liveRef.current = null;
          }
        }
      };
      recognition.start();
      liveRef.current = recognition;
    } catch {
      liveRef.current = null;
    }
  }

  function playAyah(ayah: number) {
    stopAudio();
    const element = audioRef.current ?? new Audio();
    audioRef.current = element;
    element.src = `${AUDIO_BASE}/${SURAH}${String(ayah).padStart(3, '0')}.mp3`;
    const next = passage.verses.find((verse) => verse.number === ayah + 1);
    element.onended = () => {
      if (next) playAyah(next.number);
      else setPlayingAyah(null);
    };
    setPlayingAyah(ayah);
    void element.play().catch(() => {
      setPlayingAyah(null);
      setAudioFailed(true);
    });
  }

  async function reviewBlob(blob: Blob) {
    setRecState('reviewing');
    setNotice(null);

    // Checked here as well as on the server: a host that refuses the body at the
    // edge never lets the request reach our handler, so its own 413 would be the
    // only answer. Refusing a long recording before it is sent gives a sentence
    // the visitor can act on.
    if (blob.size > MAX_AUDIO_BYTES) {
      setRecState('idle');
      setNotice(
        `That recording is larger than ${MAX_AUDIO_LABEL}. Recite a few ayahs at a time and try again.`,
      );
      track('review_failed', { surah: SURAH, stage, error: 'too_large' });
      return;
    }

    const form = new FormData();
    form.append('audio', blob, `recitation.${extensionFor(blob.type)}`);
    form.append('verses', JSON.stringify(passage.verses));

    try {
      const response = await fetch('/api/review', { method: 'POST', body: form });
      if (response.status === 413) {
        setRecState('idle');
        setNotice(
          `That recording is larger than ${MAX_AUDIO_LABEL}. Recite a few ayahs at a time and try again.`,
        );
        track('review_failed', { surah: SURAH, stage, status: 413, error: 'too_large' });
        return;
      }
      const payload = (await response.json()) as
        | ReviewResponse
        | { error: string; detail?: string };
      if (!response.ok || !('status' in payload)) {
        const detail =
          'detail' in payload && payload.detail ? payload.detail : 'The review service did not answer.';
        setRecState('idle');
        setNotice(detail);
        track('review_failed', {
          surah: SURAH,
          stage,
          status: response.status,
          error: 'error' in payload ? payload.error : 'unknown',
        });
        return;
      }
      setReview(payload);
      setRecState('idle');
      // The teacher answers the attempt straight away, as in the prototype.
      const note = ustazNote(payload, attemptRef.current);
      attemptRef.current += 1;
      setUstazLine(note);
      void speak(note);
      track('review_ok', {
        surah: SURAH,
        stage,
        accuracy: payload.accuracy,
        processing_ms: payload.processingMs,
      });
    } catch (cause) {
      setRecState('idle');
      setNotice(
        cause instanceof Error && cause.message
          ? `Could not reach the review service: ${cause.message}`
          : 'Could not reach the review service. Check your connection and try again.',
      );
      track('review_failed', { surah: SURAH, stage, error: 'network' });
    }
  }

  /**
   * Speak one note in the ustaz's voice.
   *
   * The key stays on the server: this posts text to `/api/ustaz` and plays the
   * MP3 that comes back. A browser that blocks the sound is not an error the
   * visitor should chase — the note is on screen and the button is a tap away.
   */
  async function speak(text: string) {
    if (voiceBusy) return;
    voiceRef.current?.pause();
    voiceRef.current = null;
    setVoiceBusy(true);
    setVoiceFailed(false);
    try {
      const response = await fetch('/api/ustaz', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ text }),
      });
      if (!response.ok) {
        setVoiceFailed(true);
        return;
      }
      const url = URL.createObjectURL(await response.blob());
      const audio = new Audio(url);
      voiceRef.current = audio;
      audio.onended = () => {
        URL.revokeObjectURL(url);
        if (voiceRef.current === audio) voiceRef.current = null;
      };
      await audio.play().catch(() => setVoiceFailed(true));
    } catch {
      setVoiceFailed(true);
    } finally {
      setVoiceBusy(false);
    }
  }

  function finishRecording() {
    stopTicker();
    stopLive();
    const ms = Date.now() - startedAtRef.current;
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;

    if (ms < MIN_MS || chunksRef.current.length === 0) {
      setRecState('idle');
      setNotice('That was too short to review. Tap the microphone and recite the whole surah.');
      setElapsed(0);
      setLiveIndex(-1);
      return;
    }

    const mime = recorderRef.current?.mimeType || 'audio/webm';
    const blob = new Blob(chunksRef.current, { type: mime });
    void reviewBlob(blob);
  }

  async function startRecording() {
    setNotice(null);
    setReview(null);
    setLiveIndex(-1);
    cursorRef.current = 0;
    stopAudio();

    const ticket = micRequestRef.current + 1;
    micRequestRef.current = ticket;

    try {
      const stream = await openMicrophone();
      if (micRequestRef.current !== ticket) {
        // The visitor moved on while the request was open: the stream is ours to
        // release, not to record.
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      streamRef.current = stream;
      const mimeType = pickMimeType();
      const recorder = mimeType ? new MediaRecorder(stream, { mimeType }) : new MediaRecorder(stream);
      recorderRef.current = recorder;
      chunksRef.current = [];
      recorder.ondataavailable = (event) => {
        if (event.data.size > 0) chunksRef.current.push(event.data);
      };
      recorder.onstop = finishRecording;

      startedAtRef.current = Date.now();
      recorder.start(250);
      setRecState('recording');
      setElapsed(0);
      startLive();

      tickerRef.current = window.setInterval(() => {
        const ms = Date.now() - startedAtRef.current;
        setElapsed(ms);
        if (ms >= MAX_MS) recorder.stop();
      }, 200);
    } catch (cause) {
      if (micRequestRef.current !== ticket) return;
      const name = cause instanceof Error ? cause.name : 'Error';
      track('mic_denied', { surah: SURAH, stage, reason: name });
      setRecState('idle');
      setNotice(
        name === 'NotAllowedError'
          ? 'Microphone access was blocked. Allow it for this site, then try again.'
          : name === 'TimeoutError'
            ? 'The microphone did not answer. Allow microphone access for this site in your browser, then try again.'
            : 'No microphone was available. Check that another app is not using it.',
      );
    }
  }

  function stopRecording() {
    recorderRef.current?.stop();
  }

  function finishStage(status: 'ok' | 'unavailable') {
    micRequestRef.current += 1;
    const event = STAGE_EVENT[stage];
    if (event) {
      track(event, {
        surah: SURAH,
        stage,
        duration_ms: Date.now() - stageStartRef.current,
        review: status,
        accuracy: review?.accuracy ?? null,
      });
    }
    stopLive();
    stopAudio();
    setNotice(null);
    setReview(null);
    setElapsed(0);
    setLiveIndex(-1);
    if (stage === 'listen') setStage('echo');
    else if (stage === 'echo') setStage('recall');
    else if (stage === 'recall') setStage('full');
    else if (stage === 'full') setStage('complete');
  }

  /**
   * Recite the same step again after a review.
   *
   * The review replaces the microphone, so without this a visitor could only
   * try a step a second time by finishing the whole demo. Starting the
   * recording from the same click keeps the microphone prompt tied to the
   * visitor's gesture.
   */
  function retryStep() {
    micRequestRef.current += 1;
    setReview(null);
    setUstazLine(null);
    setVoiceFailed(false);
    setNotice(null);
    setRecState('idle');
    setElapsed(0);
    setLiveIndex(-1);
    cursorRef.current = 0;
    voiceRef.current?.pause();
    voiceRef.current = null;
    void startRecording();
  }

  function restart() {
    micRequestRef.current += 1;
    setStage('listen');
    setReview(null);
    setUstazLine(null);
    setVoiceFailed(false);
    voiceRef.current?.pause();
    voiceRef.current = null;
    setNotice(null);
    setRecState('idle');
    setElapsed(0);
    setLiveIndex(-1);
  }

  const mask: 'none' | 'half' | 'all' =
    stage === 'recall' ? 'half' : stage === 'full' ? 'all' : 'none';
  const revealed = stage === 'complete' || Boolean(review);
  const recording = recState === 'recording';
  // The floating control takes over from the inline start/stop pair. It is gone
  // once there is nothing left to record, so it never sits over the waitlist.
  const dockOpen = stage !== 'listen' && stage !== 'complete' && !review;
  const tajweedCues = useMemo(
    () => tajweedCuesForVerses(SURAH, passage.verses.map((verse) => verse.number)),
    [passage],
  );

  return (
    <section className={`demo-page${dockOpen ? ' has-dock' : ''}`}>
      <div className="container demo-container">
        <header className="demo-head">
          <Link to="/" className="brand">
            <img src="/brand/memmu.png" alt="" width={32} height={32} />
            Mutqin
          </Link>
          <span className="tiny muted">
            {SURAH_NAME} · {SURAH}
          </span>
          <Link className="btn btn-quiet btn-sm" to="/">
            Leave demo
          </Link>
        </header>

        <ol className="stage-rail" aria-label="Demo progress">
          {STAGES.map((item, index) => (
            <li
              key={item.key}
              className={
                stage === 'complete' || index < stageIndex
                  ? 'done'
                  : index === stageIndex
                    ? 'active'
                    : ''
              }
            >
              <span className="stage-dot" aria-hidden="true">
                {stage === 'complete' || index < stageIndex ? '✓' : index + 1}
              </span>
              {item.label}
            </li>
          ))}
        </ol>

        {stage !== 'complete' && (
          <div className="memmu-guide">
            {guideOpen ? (
              <>
                <img className="memmu-guide-face" src="/brand/memmu.png" alt="" width={36} height={36} />
                <div className="memmu-guide-body">
                  <p className="memmu-guide-name">
                    Memmu
                    <span className="tiny muted">
                      {' '}
                      · step {stageIndex + 1} of 4
                    </span>
                  </p>
                  <p className="memmu-guide-line">{MEMU_LINES[stage]}</p>
                  <p className="tiny muted">{MEMU_HINTS[stage]}</p>
                </div>
                <button
                  className="memmu-guide-hide"
                  type="button"
                  onClick={() => setGuideOpen(false)}
                >
                  Hide
                </button>
              </>
            ) : (
              <button
                className="memmu-guide-open"
                type="button"
                onClick={() => setGuideOpen(true)}
              >
                <img src="/brand/memmu.png" alt="" width={22} height={22} />
                Ask Memmu what to do
              </button>
            )}
          </div>
        )}

        {stage !== 'complete' && (
          <div className="demo-card">
            <p className="demo-tip">{STAGES[stageIndex]?.tip}</p>

            <div className={`demo-ayahs${recording ? ' following' : ''}`} dir="rtl" lang="ar">
              {passage.verses.map((verse) => (
                <div
                  className={`demo-ayah${playingAyah === verse.number ? ' playing' : ''}${
                    liveAyah === verse.number ? ' live' : ''
                  }`}
                  key={verse.number}
                  ref={(node) => {
                    ayahRefs.current[verse.number] = node;
                  }}
                >
                  <p className="demo-ayah-text">
                    {words
                      .filter((word) => word.ayah === verse.number)
                      .map((word) => {
                        const verdictWord = verdictByIndex.get(word.index);
                        const masked =
                          mask === 'all' || (mask === 'half' && word.index % 2 === 1);
                        // `liveIndex` is the last word the recogniser heard, so
                        // that word is the one being recited now.
                        const read = recording && word.index <= liveIndex;
                        const current = recording && word.index === liveIndex;
                        const next = recording && word.index === liveIndex + 1;

                        if (masked && !revealed && !read) {
                          return (
                            <span
                              key={word.index}
                              className={`word-blank${next ? ' live-next' : ''}`}
                              style={{
                                minWidth: `${Math.max(2, Math.min(7, word.text.length * 0.42))}ch`,
                              }}
                            >
                              <span className="sr-only">{word.text}</span>
                            </span>
                          );
                        }

                        return (
                          <span
                            key={word.index}
                            className={`demo-word${current ? ' live-current' : ''}${
                              stage === 'listen'
                                ? ''
                                : ` heard-${verdictWord?.verdict ?? 'none'}`
                            }`}
                          >
                            {word.text}
                          </span>
                        );
                      })}
                  </p>
                  <span className="demo-ayah-no">{verse.number}</span>
                </div>
              ))}
            </div>

            {stage === 'listen' && (
              <div className="listen-row">
                {/* One control for the whole surah: it plays ayah 1 and carries
                    on through each ayah, so listening is a single tap. */}
                <button
                  type="button"
                  className={`listen-btn${playingAyah !== null ? ' playing' : ''}`}
                  onClick={() =>
                    playingAyah !== null
                      ? stopAudio()
                      : playAyah(passage.verses[0]?.number ?? 1)
                  }
                >
                  <AudioGlyph playing={playingAyah !== null} />
                  {playingAyah !== null
                    ? `Pause · Ayah ${playingAyah} of ${passage.verses.length}`
                    : `Play ${SURAH_NAME}`}
                </button>
                {audioFailed && (
                  <p className="tiny muted">
                    Audio could not load from the recitation library. You can still continue.
                  </p>
                )}
              </div>
            )}


            {recState === 'reviewing' && (
              <div className="mic-row">
                <p className="demo-working">
                  <span className="spinner" aria-hidden="true" /> Listening to your recitation…
                </p>
              </div>
            )}

            {notice && (
              <div className="notice notice-warn" style={{ marginTop: '1rem' }}>
                {notice}
                <button
                  className="btn btn-ghost btn-sm"
                  type="button"
                  style={{ marginTop: '0.7rem' }}
                  onClick={() => finishStage('unavailable')}
                >
                  Continue without a review
                </button>
              </div>
            )}

            {review && (
              <div className="review-line">
                <div
                  className={`ring${review.unevaluable ? ' unevaluable' : ''}`}
                  style={{ ['--pct' as string]: review.unevaluable ? '18' : String(review.accuracy) }}
                >
                  <span>{review.unevaluable ? '–' : `${review.accuracy}%`}</span>
                </div>
                <div>
                  <strong>
                    {verdict === 'strong'
                      ? "Masha'Allah — that was clear."
                      : verdict === 'unevaluable'
                        ? 'We could not review that reliably.'
                        : 'Good attempt.'}
                  </strong>
                  <p className="small muted">
                    {review.unevaluable
                      ? 'A quieter room or holding the phone closer usually fixes it.'
                      : `${review.matched} of ${review.total} words heard.`}
                  </p>
                </div>
              </div>
            )}

            {review && ustazLine && (
              <div className="ustaz ustaz-inline">
                <span className="ustaz-mark" aria-hidden="true">
                  أ
                </span>
                <div>
                  <p className="eyebrow">Your ustaz</p>
                  <p className="ustaz-says">{ustazLine}</p>
                  <button
                    className="btn btn-quiet btn-sm"
                    type="button"
                    disabled={voiceBusy}
                    onClick={() => void speak(ustazLine)}
                  >
                    {voiceBusy ? 'Speaking…' : 'Hear the ustaz'}
                  </button>
                  {voiceFailed && (
                    <p className="tiny muted">
                      The voice could not play here. Tap “Hear the ustaz” to try again, or read the
                      note above.
                    </p>
                  )}
                </div>
              </div>
            )}

            {review && tajweedCues.length > 0 && (
              <div className="tajweed-card">
                <p className="eyebrow">Tajweed review</p>
                <p className="tiny muted">
                  A text lesson on the words you just recited — it does not judge how you sounded.
                </p>
                <ul className="tajweed-list">
                  {tajweedCues.map((cue) => (
                    <li key={`${cue.verseNumber}-${cue.word}-${cue.ruleId}`}>
                      <div>
                        <p className="tajweed-rule">
                          {cue.ruleName}{' '}
                          <span className="tajweed-arabic" lang="ar" dir="rtl">
                            {cue.arabicName}
                          </span>
                        </p>
                        <p className="small muted">
                          <span className="tajweed-word" lang="ar" dir="rtl">
                            {cue.word}
                          </span>{' '}
                          · ayah {cue.verseNumber}
                        </p>
                        <p className="tiny">{cue.guidance}</p>
                      </div>
                      <button
                        className="btn btn-quiet btn-sm"
                        type="button"
                        disabled={voiceBusy}
                        onClick={() => void speak(tajweedLessonLine(cue))}
                      >
                        Hear it
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            )}

            <div className={`demo-actions${review ? ' demo-actions-review' : ''}`}>
              {stage === 'listen' ? (
                <button
                  className="btn btn-primary"
                  type="button"
                  onClick={() => finishStage('ok')}
                >
                  Continue to Echo
                </button>
              ) : review || notice ? (
                <>
                  <button
                    className="btn btn-primary"
                    type="button"
                    onClick={() => finishStage('ok')}
                  >
                    {stage === 'echo'
                      ? 'Continue to Recall'
                      : stage === 'recall'
                        ? 'Continue to Full Recall'
                        : 'Finish the demo'}
                  </button>
                  {review && (
                    <button className="btn btn-quiet" type="button" onClick={retryStep}>
                      Try this step again
                    </button>
                  )}
                </>
              ) : (
                <div className="demo-actions-quiet">
                  <p className="tiny muted">
                    {stage === 'echo'
                      ? 'Step 2 of 4 · Echo'
                      : stage === 'recall'
                        ? 'Step 3 of 4 · Recall'
                        : 'Step 4 of 4 · Full Recall'}
                  </p>
                  {/* A visitor who cannot record — no microphone, a quiet room,
                      a blocked permission — must still be able to finish. This
                      is the difference between leaving the demo and completing
                      it, so it is always available and never hidden. */}
                  <button
                    className="btn btn-quiet btn-sm"
                    type="button"
                    onClick={() => finishStage('unavailable')}
                  >
                    Skip this step
                  </button>
                </div>
              )}
            </div>
          </div>
        )}

        {dockOpen && (
          <div className={`demo-mic-dock${recording ? ' live' : ''}`}>
            <p className="demo-mic-label">
              {recording
                ? 'Listening for recitation…'
                : recState === 'reviewing'
                  ? 'Reviewing your recitation…'
                  : stage === 'full'
                    ? 'Press to recite from memory'
                    : 'Press to recite'}
            </p>
            <button
              className={`demo-mic${recording ? ' live' : ''}`}
              type="button"
              disabled={recState === 'reviewing'}
              onClick={() => (recording ? stopRecording() : void startRecording())}
              aria-label={recording ? 'Stop reciting' : 'Start reciting'}
            >
              <span className="demo-mic-aura" aria-hidden="true" />
              <span className="demo-mic-ring" aria-hidden="true" />
              {recording ? <span className="stop-square" aria-hidden="true" /> : <MicGlyph />}
            </button>
            <p className="demo-mic-hint">
              {recording
                ? `${(elapsed / 1000).toFixed(1)}s · tap to stop`
                : recState === 'reviewing'
                  ? 'This takes a few seconds.'
                  : !follow
                    ? 'Live highlighting is not available here, but your recording is still reviewed.'
                    : 'Tap the circle to start, and again when you finish.'}
            </p>
          </div>
        )}

        {stage === 'complete' && (
          <div className="conversion">
            {/* The teacher speaks once the visitor has finished, before the ask.
                It is the same voice the method is taught in, so the invitation to
                the waitlist comes from a person rather than a banner. */}
            <div className="ustaz">
              <span className="ustaz-mark" aria-hidden="true">
                أ
              </span>
              <div>
                <p className="eyebrow">Your ustaz</p>
                <p className="ustaz-says">
                  Masha'Allah — you heard Al-Kawthar, echoed it, recalled it, and then recited it
                  with nothing in front of you. That is the whole method: listen, repeat, remember.
                  Carry it into your prayers this week and it will stay with you.
                </p>
                <p className="ustaz-says">
                  If you would like to know the day Mutqin is ready, leave your name and email
                  below — one message when it opens, and that is all.
                </p>
              </div>
            </div>
            <p className="eyebrow">Demo complete</p>
            <h1>Imagine what consistent learning with Mutqin could do for you.</h1>
            <div className="conversion-grid">
              <div className="conversion-note">
                <p className="small">
                  You just took Al-Kawthar through Listen, Echo, Recall and Full Recall — the same
                  loop Mutqin uses for every surah you memorise.
                </p>
                <button className="btn btn-quiet btn-sm" type="button" onClick={restart}>
                  Take the demo again
                </button>
              </div>
              <div className="waitlist-card">
                <WaitlistForm source="demo" compact />
              </div>
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
