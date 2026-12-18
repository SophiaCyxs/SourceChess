(() => {
  let worker = null;
  let engineReady = false;
  let currentRequestId = null;
  let currentTargetDepth = 18;
  let currentMovetimeSec = 3;
  let currentFinalMoveOnly = true;
  let currentTurn = 'w';
  let lineMap = new Map();
  let lastEmitTime = 0;

  function notifyBridgeStatus(ready, errorMessage = null) {
    try {
      if (window.EngineBridge && typeof window.EngineBridge.onEngineStatus === 'function') {
        window.EngineBridge.onEngineStatus(Boolean(ready), errorMessage ? String(errorMessage) : '');
      }
    } catch (_) {}
  }

  function sendEngineUpdate(payload) {
    try {
      if (window.EngineBridge && typeof window.EngineBridge.onEngineUpdate === 'function') {
        window.EngineBridge.onEngineUpdate(JSON.stringify(payload));
      }
    } catch (_) {}
  }

  function isValidFen(fen) {
    if (typeof fen !== 'string') return false;
    const parts = fen.trim().split(/\s+/);
    if (parts.length < 4) return false;
    const rows = parts[0].split('/');
    if (rows.length !== 8) return false;
    let whiteKings = 0;
    let blackKings = 0;
    for (let r = 0; r < 8; r++) {
      let files = 0;
      for (const ch of rows[r]) {
        if (ch >= '1' && ch <= '8') {
          files += Number(ch);
        } else if ('PNBRQKpnbrqk'.includes(ch)) {
          files += 1;
          if (ch === 'K') whiteKings++;
          if (ch === 'k') blackKings++;
          if ((r === 0 || r === 7) && (ch === 'P' || ch === 'p')) return false;
        } else {
          return false;
        }
      }
      if (files !== 8) return false;
    }
    return whiteKings === 1 && blackKings === 1;
  }

  function resetWorker() {
    if (worker) {
      try { worker.terminate(); } catch (_) {}
    }
    worker = null;
    engineReady = false;
    notifyBridgeStatus(false, '');
  }

  function initWorker() {
    if (worker) return;
    try {
      const workerUrl = 'https://appassets.androidplatform.net/assets/engine/stockfish-19-lite-single.js';
      worker = new Worker(workerUrl);

      worker.onerror = (err) => {
        if (err && typeof err.preventDefault === 'function') {
          err.preventDefault();
        }
        const msg = err?.message || 'Worker error';
        resetWorker();
        notifyBridgeStatus(false, msg);
        setTimeout(initWorker, 300);
      };

      worker.onmessageerror = () => {
        resetWorker();
        notifyBridgeStatus(false, 'Worker message error');
        setTimeout(initWorker, 300);
      };

      worker.onmessage = (event) => {
        const raw = typeof event.data === 'string' ? event.data : String(event.data || '');
        if (!raw) return;

        if (raw === 'uciok') {
          worker.postMessage('setoption name Hash value 32');
          worker.postMessage('isready');
          return;
        }

        if (raw === 'readyok') {
          engineReady = true;
          notifyBridgeStatus(true, '');
          return;
        }

        if (!currentRequestId) return;

        if (raw.startsWith('info ') && raw.includes(' pv ')) {
          const depthMatch = raw.match(/\bdepth (\d+)/);
          const multiPvMatch = raw.match(/\bmultipv (\d+)/);
          const scoreMatch = raw.match(/\bscore (cp|mate) (-?\d+)/);
          const pvMatch = raw.match(/\bpv (.+)$/);

          if (!depthMatch || !scoreMatch || !pvMatch) return;

          const depth = parseInt(depthMatch[1], 10);
          const multipv = multiPvMatch ? parseInt(multiPvMatch[1], 10) : 1;
          const scoreType = scoreMatch[1];
          let scoreValue = parseInt(scoreMatch[2], 10);

          if (currentTurn === 'b') {
            scoreValue = -scoreValue;
          }

          const moves = pvMatch[1].trim().split(/\s+/);
          const uciMove = moves[0];
          if (!uciMove || uciMove.length < 4) return;

          lineMap.set(multipv, {
            multipv,
            depth,
            scoreType,
            scoreValue,
            uciMove,
            from: uciMove.slice(0, 2),
            to: uciMove.slice(2, 4),
            promotion: uciMove.length > 4 ? uciMove[4] : undefined,
            pv: moves.slice(0, 12)
          });

          const now = Date.now();
          if (!currentFinalMoveOnly && (now - lastEmitTime >= 65 || depth >= currentTargetDepth)) {
            lastEmitTime = now;
            emitUpdate(depth, false, null);
          } else if (currentFinalMoveOnly && now - lastEmitTime >= 250) {
            lastEmitTime = now;
            emitProgressOnly(depth);
          }
        } else if (raw.startsWith('bestmove ')) {
          const best = raw.split(/\s+/)[1] || null;
          const maxDepth = Array.from(lineMap.values()).reduce((acc, l) => Math.max(acc, l.depth), 0);
          emitUpdate(maxDepth || currentTargetDepth, true, best && best !== '(none)' ? best : null);
        }
      };

      worker.postMessage('uci');
    } catch (e) {
      notifyBridgeStatus(false, e?.message || 'Failed to start Stockfish 19 worker');
    }
  }

  function emitProgressOnly(depth) {
    sendEngineUpdate({
      requestId: currentRequestId,
      depth,
      targetDepth: currentTargetDepth,
      lines: [],
      bestmove: null,
      done: false
    });
  }

  function emitUpdate(depth, done, bestmove) {
    const lines = Array.from(lineMap.values()).sort((a, b) => a.multipv - b.multipv);
    sendEngineUpdate({
      requestId: currentRequestId,
      depth,
      targetDepth: currentTargetDepth,
      lines,
      bestmove,
      done
    });
  }

  window.__sf19StartAnalysis = function (payloadJson) {
    let msg;
    try {
      msg = typeof payloadJson === 'string' ? JSON.parse(payloadJson) : payloadJson;
    } catch (_) {
      return;
    }
    const { requestId, fen, depth, movetimeSec, finalMoveOnly, multiPv } = msg || {};
    if (!isValidFen(fen)) {
      currentRequestId = null;
      return;
    }
    initWorker();
    currentRequestId = requestId;
    currentTargetDepth = Math.max(10, Math.min(40, Number(depth) || 18));
    currentMovetimeSec = Math.max(1, Math.min(10, Number(movetimeSec) || 3));
    currentFinalMoveOnly = finalMoveOnly !== false;
    currentTurn = fen.split(' ')[1] === 'b' ? 'b' : 'w';
    lineMap = new Map();
    lastEmitTime = 0;

    const movetimeMs = currentMovetimeSec * 1000;

    const sendCommands = () => {
      if (!worker) return;
      worker.postMessage('stop');
      worker.postMessage(`setoption name MultiPV value ${Math.max(1, Math.min(3, Number(multiPv) || 2))}`);
      worker.postMessage(`position fen ${fen}`);
      worker.postMessage(`go depth ${currentTargetDepth} movetime ${movetimeMs}`);
    };

    if (engineReady) {
      sendCommands();
    } else {
      const check = setInterval(() => {
        if (currentRequestId !== requestId) {
          clearInterval(check);
          return;
        }
        if (engineReady) {
          clearInterval(check);
          sendCommands();
        }
      }, 30);
    }
  };

  window.__sf19StopAnalysis = function () {
    currentRequestId = null;
    if (worker) {
      try { worker.postMessage('stop'); } catch (_) {}
    }
  };

  initWorker();
})();
