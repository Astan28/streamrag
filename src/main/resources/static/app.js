const form = document.getElementById('start-form');
const fileName = document.getElementById('file-name');
const message = document.getElementById('message');
const video = document.getElementById('video');

let hls;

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

// The playlist does not exist until FFmpeg finishes the first segment.
async function waitForPlaylist(streamId, url) {
  while (!(await fetch(url)).ok) {
    const { status } = await fetchJson(`/api/streams/${streamId}`);
    if (status === 'FAILED') {
      throw new Error('Nie udało się przetworzyć nagrania.');
    }
    await new Promise(resolve => setTimeout(resolve, 1000));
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

async function open(streamId, playlistUrl) {
  // Keeping the id in the URL lets a page refresh rejoin the stream.
  history.replaceState(null, '', `?stream=${streamId}`);
  showMessage('Czekam na pierwszy segment…');
  await waitForPlaylist(streamId, playlistUrl);
  showMessage('');
  play(playlistUrl);
}

form.addEventListener('submit', async event => {
  event.preventDefault();
  const button = form.querySelector('button');
  button.disabled = true;
  try {
    const { streamId, playlistUrl } = await fetchJson('/api/streams', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ fileName: fileName.value.trim() }),
    });
    await open(streamId, playlistUrl);
  } catch (error) {
    showMessage(error.message, true);
    // Only one stream can run at a time, so offer the one that already does.
    if (error.problem?.status === 409 && error.problem.streamId) {
      const link = document.createElement('a');
      link.href = `?stream=${encodeURIComponent(error.problem.streamId)}`;
      link.textContent = 'Dołącz do trwającej transmisji';
      message.append(' ', link);
    }
  } finally {
    button.disabled = false;
  }
});

const joined = new URLSearchParams(location.search).get('stream');
if (joined) {
  const id = encodeURIComponent(joined);
  open(id, `/hls/${id}/index.m3u8`).catch(error => showMessage(error.message, true));
}
