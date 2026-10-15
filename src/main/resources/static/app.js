// Text from the LLM, the transcript and the server is only ever inserted with textContent.

const startForm = document.getElementById('start-form');
const fileName = document.getElementById('file-name');
const message = document.getElementById('message');
const video = document.getElementById('video');
const indexStatus = document.getElementById('index-status');
const conversation = document.getElementById('conversation');
const askForm = document.getElementById('ask-form');
const question = document.getElementById('question');
const askButton = askForm.querySelector('button');

const POLL_MS = 3000;

let hls;
let currentStream;

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

function formatTime(ms) {
  const seconds = Math.floor(ms / 1000);
  const pad = value => String(value).padStart(2, '0');
  return `${pad(Math.floor(seconds / 60))}:${pad(seconds % 60)}`;
}

function element(tag, className, text) {
  const node = document.createElement(tag);
  node.className = className;
  node.textContent = text;
  return node;
}

function showMessage(text, isError = false) {
  message.textContent = text;
  message.classList.toggle('error', isError);
}

async function fetchJson(url, options) {
  const response = await fetch(url, options);
  const body = await response.json();
  if (!response.ok) {
    const error = new Error(body.detail || `Błąd ${response.status}`);
    error.problem = body;
    throw error;
  }
  return body;
}

function postJson(url, body) {
  return fetchJson(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
}

// --- stream ---

// The playlist does not exist until FFmpeg finishes the first segment.
async function waitForPlaylist(streamId, url) {
  while (!(await fetch(url)).ok) {
    const { status } = await fetchJson(`/api/streams/${streamId}`);
    if (status === 'FAILED') {
      throw new Error('Nie udało się przetworzyć nagrania.');
    }
    await sleep(1000);
  }
}

function play(url) {
  hls?.destroy();
  // Without startPosition hls.js would jump to the live edge.
  hls = new Hls({ startPosition: 0 });
  hls.on(Hls.Events.ERROR, (_, data) => {
    if (data.fatal) {
      showMessage(`Błąd odtwarzania: ${data.details}`, true);
    }
  });
  hls.loadSource(url);
  hls.attachMedia(video);
  video.play().catch(() => {}); // autoplay may be blocked; the controls still work
}

async function trackIndexing(streamId) {
  while (streamId === currentStream) {
    try {
      const { status, indexedUntilMs } = await fetchJson(`/api/streams/${streamId}`);
      if (streamId !== currentStream) {
        return;
      }
      const indexed = indexedUntilMs > 0 ? `Zaindeksowano do ${formatTime(indexedUntilMs)}` : 'Nic jeszcze nie zaindeksowano';
      const suffix = { COMPLETED: ' (koniec transmisji)', FAILED: ' (transmisja przerwana)' }[status] ?? '';
      indexStatus.textContent = indexed + suffix;
      question.disabled = askButton.disabled = indexedUntilMs === 0;
      if (status !== 'PROCESSING') {
        return;
      }
    } catch (error) {
      if (error.problem?.status === 404) {
        return;
      }
      indexStatus.textContent = 'Nie można odczytać stanu indeksowania.';
    }
    await sleep(POLL_MS);
  }
}

async function open(streamId, playlistUrl) {
  currentStream = streamId;
  conversation.replaceChildren();
  // Keeping the id in the URL lets a page refresh rejoin the stream.
  history.replaceState(null, '', `?stream=${streamId}`);
  showMessage('Czekam na pierwszy segment…');
  trackIndexing(streamId);
  await waitForPlaylist(streamId, playlistUrl);
  showMessage('');
  play(playlistUrl);
}

startForm.addEventListener('submit', async event => {
  event.preventDefault();
  const button = startForm.querySelector('button');
  button.disabled = true;
  try {
    const { streamId, playlistUrl } = await postJson('/api/streams', { fileName: fileName.value.trim() });
    await open(streamId, playlistUrl);
  } catch (error) {
    showMessage(error.message, true);
    // Only one stream can run at a time, so offer the one that already does.
    if (error.problem?.status === 409 && error.problem.streamId) {
      const link = element('a', '', 'Dołącz do trwającej transmisji');
      link.href = `?stream=${encodeURIComponent(error.problem.streamId)}`;
      message.append(' ', link);
    }
  } finally {
    button.disabled = false;
  }
});

// --- questions ---

function seekTo(ms) {
  video.currentTime = ms / 1000;
  video.play().catch(() => {});
}

function citationButton({ startMs, endMs, text }) {
  const button = element('button', '', `[${formatTime(startMs)}]`);
  button.type = 'button';
  button.title = text;
  button.setAttribute('aria-label', `Przewiń do ${formatTime(startMs)}, fragment do ${formatTime(endMs)}`);
  button.addEventListener('click', () => seekTo(startMs));
  return button;
}

function renderAnswer(item, { answerable, answer, citations }) {
  if (!answerable) {
    item.append(element('p', 'pending', 'Nie ma odpowiedzi w dotychczas zaindeksowanej części nagrania.'));
    return;
  }
  const sources = element('div', 'citations', '');
  sources.append(...citations.map(citationButton));
  item.append(element('p', '', answer), sources);
}

askForm.addEventListener('submit', async event => {
  event.preventDefault();
  const text = question.value.trim();
  if (!text) {
    return;
  }
  const streamId = currentStream;
  const item = element('li', '', '');
  const pending = element('p', 'pending', 'Szukam odpowiedzi…');
  item.append(element('p', 'question', text), pending);
  conversation.append(item);
  item.scrollIntoView({ block: 'end' });
  question.value = '';
  askButton.disabled = true;
  try {
    const answer = await postJson(`/api/streams/${streamId}/ask`, { question: text });
    pending.remove();
    renderAnswer(item, answer);
  } catch (error) {
    pending.remove();
    item.append(element('p', 'error', error.message));
  } finally {
    askButton.disabled = false;
    item.scrollIntoView({ block: 'end' });
    question.focus();
  }
});

const joined = new URLSearchParams(location.search).get('stream');
if (joined) {
  const id = encodeURIComponent(joined);
  open(id, `/hls/${id}/index.m3u8`).catch(error => showMessage(error.message, true));
}
