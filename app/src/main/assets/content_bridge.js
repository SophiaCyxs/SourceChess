(() => {
  if (window.__sf19Loaded) {
    if (typeof window.__sf19ForceScan === 'function') {
      window.__sf19ForceScan();
    }
    return;
  }
  window.__sf19Loaded = true;

  if (!document.getElementById('sf19-arrow-style')) {
    const style = document.createElement('style');
    style.id = 'sf19-arrow-style';
    style.textContent = `.sf19-arrow-overlay {
  position: fixed !important;
  pointer-events: none !important;
  z-index: 2147483640 !important;
  overflow: visible;
  user-select: none;
  margin: 0 !important;
  padding: 0 !important;
}`;
    (document.head || document.documentElement).appendChild(style);
  }

  const FILES = ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h'];
  const PIECE_MAP = {
    wp: 'P', wn: 'N', wb: 'B', wr: 'R', wq: 'Q', wk: 'K',
    bp: 'p', bn: 'n', bb: 'b', br: 'r', bq: 'q', bk: 'k'
  };
  const ROLE_TO_LETTER = {
    pawn: 'p', knight: 'n', bishop: 'b', rook: 'r', queen: 'q', king: 'k'
  };
  const LETTER_TO_ROLE = {
    p: 'pawn', n: 'knight', b: 'bishop', r: 'rook', q: 'queen', k: 'king'
  };
  const UNICODE_PIECES = {
    '♔': 'wk', '♕': 'wq', '♖': 'wr', '♗': 'wb', '♘': 'wn', '♙': 'wp',
    '♚': 'bk', '♛': 'bq', '♜': 'br', '♝': 'bb', '♞': 'bn', '♟': 'bp'
  };

  let settings = {
    enabled: true,
    depth: 18,
    movetimeSec: 3,
    finalMoveOnly: true,
    autoMove: false,
    premoveMode: false,
    premoveLimit: 2,
    multiPv: 2,
    sideFilter: 'auto',
    arrowOpacity: 0.88,
    showEvalBadge: true
  };

  let currentBoard = null;
  let overlaySvg = null;
  let boardObserver = null;
  let moveListObserver = null;
  let resizeObserver = null;
  let scanTimerToken = 0;
  let bodyScanTimer = null;

  let lastBoardSignature = '';
  let lastAnalyzedFen = '';
  let lastAutoMovedFen = '';
  let lastPremovedFen = '';
  let lastAnalyzedTurn = 'w';
  let lastAnalyzedGrid = null;
  let lastRequestId = 0;
  let activeRequestId = 0;
  let activeIsPremoveSearch = false;
  let latestLines = [];
  let premoveLines = [];
  let prevGrid = null;
  let enPassantSquare = '-';
  let movedFlags = { wk: false, wra: false, wrh: false, bk: false, bra: false, brh: false };

  const delayCallbacks = new Map();
  let nextDelayToken = 1;

  function sendToHost(msg) {
    try {
      if (window.GrandmasterBridge && typeof window.GrandmasterBridge.postMessage === 'function') {
        window.GrandmasterBridge.postMessage(JSON.stringify(msg));
      }
    } catch (_) {}
  }

  function unthrottledDelay(ms) {
    return new Promise((resolve) => {
      if (document.hidden && window.GrandmasterBridge) {
        const token = nextDelayToken++;
        const fallback = setTimeout(() => {
          if (delayCallbacks.has(token)) {
            delayCallbacks.delete(token);
            resolve();
          }
        }, ms + 350);
        delayCallbacks.set(token, () => {
          clearTimeout(fallback);
          resolve();
        });
        sendToHost({ type: 'UNTHROTTLED_DELAY', token, ms });
      } else {
        setTimeout(resolve, ms);
      }
    });
  }

  window.__sf19ReceiveHostMessage = function (rawOrObj) {
    let msg;
    try {
      msg = typeof rawOrObj === 'string' ? JSON.parse(rawOrObj) : rawOrObj;
    } catch (_) {
      return;
    }
    if (!msg || !msg.type) return;

    if (msg.type === 'DELAY_COMPLETE') {
      const cb = delayCallbacks.get(msg.token);
      if (cb) {
        delayCallbacks.delete(msg.token);
        cb();
      }
      return;
    }

    if (msg.type === 'SETTINGS_UPDATED') {
      settings = { ...settings, ...msg.settings };
      if (!settings.enabled && !settings.autoMove) {
        clearArrows();
        sendToHost({ type: 'STOP_ANALYSIS' });
      } else {
        scheduleBoardScan(true);
      }
    } else if (msg.type === 'ENGINE_UPDATE') {
      if (msg.requestId !== activeRequestId) return;

      if (activeIsPremoveSearch) {
        if (!msg.done) return;
        const pv = msg.lines?.[0]?.pv || [];
        const board = findBoardElement();
        if (board && pv.length >= 2 && settings.autoMove && settings.premoveMode) {
          const flipped = isBoardFlipped(board);
          const myColor = getMyColor(flipped);
          const limit = Math.max(1, Math.min(5, Number(settings.premoveLimit) || 2));
          if (lastAnalyzedTurn !== myColor && lastAnalyzedGrid) {
            const virtualGrid = lastAnalyzedGrid.map((r) => [...r]);
            const chain = [];
            for (let step = 0; step < limit; step++) {
              const oppMove = pv[step * 2];
              const myReply = pv[step * 2 + 1];
              if (!oppMove || !myReply || oppMove.length < 4 || myReply.length < 4) break;
              applyVirtualMove(virtualGrid, oppMove);
              const replyFrom = myReply.slice(0, 2);
              if (!hasOwnPieceOnSquare(virtualGrid, replyFrom, myColor)) break;
              applyVirtualMove(virtualGrid, myReply);
              chain.push({
                from: replyFrom,
                to: myReply.slice(2, 4),
                uciMove: myReply
              });
            }
            if (chain.length > 0) {
              premoveLines = chain;
              if (settings.enabled) renderArrows();
              if (lastPremovedFen !== lastAnalyzedFen) {
                lastPremovedFen = lastAnalyzedFen;
                executePremoveChain(board, flipped, chain, myColor);
              }
            }
          }
        }
        return;
      }

      if (settings.finalMoveOnly && !msg.done) {
        return;
      }
      latestLines = msg.lines || [];
      premoveLines = [];
      if (settings.enabled) {
        renderArrows();
      } else {
        clearArrows();
      }

      if (msg.done && msg.bestmove && settings.autoMove) {
        const board = findBoardElement();
        if (board) {
          const flipped = isBoardFlipped(board);
          const allowedColor = getMyColor(flipped);
          if (lastAnalyzedTurn === allowedColor && lastAutoMovedFen !== lastAnalyzedFen) {
            lastAutoMovedFen = lastAnalyzedFen;
            executeAutoMove(board, flipped, msg.bestmove, lastAnalyzedTurn);
          }
        }
      }
    } else if (msg.type === 'FORCE_REANALYZE') {
      scheduleBoardScan(true);
    }
  };

  window.__sf19ForceScan = () => scheduleBoardScan(true);

  function getMyColor(flipped) {
    if (settings.sideFilter === 'white') return 'w';
    if (settings.sideFilter === 'black') return 'b';
    return flipped ? 'b' : 'w';
  }

  function hasOwnPieceOnSquare(grid, sq, color) {
    if (!grid || !sq || sq.length < 2) return false;
    const fileIdx = FILES.indexOf(sq[0]);
    const rankNum = parseInt(sq[1], 10);
    if (fileIdx < 0 || rankNum < 1 || rankNum > 8) return false;
    const piece = grid[8 - rankNum]?.[fileIdx];
    if (!piece) return false;
    return color === 'w' ? piece === piece.toUpperCase() : piece === piece.toLowerCase();
  }

  function applyVirtualMove(grid, uci) {
    if (!grid || !uci || uci.length < 4) return;
    const f1 = FILES.indexOf(uci[0]);
    const r1 = parseInt(uci[1], 10);
    const f2 = FILES.indexOf(uci[2]);
    const r2 = parseInt(uci[3], 10);
    if (f1 < 0 || f2 < 0 || r1 < 1 || r1 > 8 || r2 < 1 || r2 > 8) return;
    const p = grid[8 - r1][f1];
    grid[8 - r1][f1] = null;
    grid[8 - r2][f2] = p;
  }

  async function executePremoveChain(board, flipped, chain, myColor) {
    const startFen = lastAnalyzedFen;
    for (const pm of chain) {
      if (lastAnalyzedFen !== startFen) break;
      await executeAutoMove(board, flipped, pm.uciMove, myColor);
      await unthrottledDelay(95);
    }
  }

  function isReasonableBoardRect(rect) {
    if (!rect || rect.width < 160 || rect.height < 160) return false;
    const ratio = rect.width / rect.height;
    return ratio >= 0.72 && ratio <= 1.38;
  }

  function looksLikeChessBoard(el) {
    const tag = el.tagName.toLowerCase();
    if (tag === 'wc-chess-board' || tag === 'chess-board' || tag === 'cg-board') return true;
    const root = getBoardRoot(el);
    if (root.querySelector('.piece, piece, [data-square], [data-coord], [data-piece]')) return true;
    if (tag === 'svg' && root.querySelectorAll('rect').length >= 64) return true;
    if (root.querySelectorAll('img, svg, use').length >= 4) return true;
    if (root.querySelectorAll('td, [class*="square" i]').length >= 64) return true;
    return false;
  }

  function findBoardElement() {
    const explicitSelectors = [
      'wc-chess-board',
      'chess-board',
      'cg-board',
      '[data-boardid]',
      '.board-b72b1',
      '.chessboard',
      '.chess-board',
      '[id*="chessboard" i]',
      '[id*="chess-board" i]',
      '[class*="chessboard" i]',
      '[class*="chess-board" i]',
      '.board'
    ];
    for (const sel of explicitSelectors) {
      const nodes = document.querySelectorAll(sel);
      for (const el of nodes) {
        const rect = el.getBoundingClientRect();
        if (isReasonableBoardRect(rect) && looksLikeChessBoard(el)) {
          return el;
        }
      }
    }

    const sqA1 = document.querySelector('[data-square="a1"], [data-coord="a1"]');
    const sqH8 = document.querySelector('[data-square="h8"], [data-coord="h8"]');
    if (sqA1 && sqH8) {
      let ancestor = sqA1.parentElement;
      while (ancestor && ancestor !== document.body) {
        if (ancestor.contains(sqH8)) {
          const rect = ancestor.getBoundingClientRect();
          if (isReasonableBoardRect(rect)) return ancestor;
        }
        ancestor = ancestor.parentElement;
      }
    }

    const squareCandidates = document.querySelectorAll('div, section, main, table, svg');
    for (const el of squareCandidates) {
      const rect = el.getBoundingClientRect();
      if (rect.width < 200 || rect.height < 200 || Math.abs(rect.width - rect.height) > 28) continue;
      if (
        el.querySelectorAll('[data-square], [data-coord]').length === 64 ||
        (el.tagName.toLowerCase() === 'svg' && el.querySelectorAll('rect').length >= 64) ||
        (el.tagName.toLowerCase() === 'table' && el.querySelectorAll('td').length === 64)
      ) {
        return el;
      }
    }

    return null;
  }

  function getBoardRoot(board) {
    if (board.shadowRoot) return board.shadowRoot;
    return board;
  }

  function getCoordScope(board) {
    return (
      board.closest('.cg-wrap, cg-container, .board-layout-chessboard, .board-area, .game-board') ||
      board.parentElement?.parentElement ||
      board.parentElement ||
      board
    );
  }

  function isBoardFlipped(board) {
    let cur = board;
    for (let depth = 0; depth < 4 && cur && cur !== document.body; depth++) {
      if (
        cur.classList.contains('flipped') ||
        cur.classList.contains('orientation-black') ||
        cur.classList.contains('board-flipped')
      ) {
        return true;
      }
      if (cur.classList.contains('orientation-white')) {
        return false;
      }
      const flippedAttr = cur.getAttribute('flipped');
      if (flippedAttr !== null && flippedAttr !== 'false') return true;
      const orientAttr = (cur.getAttribute('data-orientation') || cur.getAttribute('orientation') || '').toLowerCase();
      if (orientAttr === 'black') return true;
      if (orientAttr === 'white') return false;
      cur = cur.parentElement;
    }

    const root = getBoardRoot(board);
    const sqA1 = root.querySelector('[data-square="a1"], [data-coord="a1"]');
    const sqH8 = root.querySelector('[data-square="h8"], [data-coord="h8"]');
    if (sqA1 && sqH8) {
      const r1 = sqA1.getBoundingClientRect();
      const r8 = sqH8.getBoundingClientRect();
      if (r1.width > 5 && r8.width > 5 && Math.abs(r1.top - r8.top) > 20) {
        return r1.top < r8.top;
      }
    }

    const scopes = [root, getCoordScope(board)];
    for (const scope of scopes) {
      const coordTexts = scope.querySelectorAll(
        'coords coord, coords text, svg.coordinates text, .coordinates text, .coordinate-light, .coordinate-dark, [class*="coord"]'
      );
      let rank1Y = null;
      let rank8Y = null;
      let fileAX = null;
      let fileHX = null;
      coordTexts.forEach((node) => {
        const txt = (node.textContent || '').trim().toLowerCase();
        if (!txt || txt.length > 1) return;
        const r = node.getBoundingClientRect();
        if (r.width === 0 && r.height === 0) return;
        if (txt === '1') rank1Y = r.top;
        if (txt === '8') rank8Y = r.top;
        if (txt === 'a') fileAX = r.left;
        if (txt === 'h') fileHX = r.left;
      });
      if (rank1Y !== null && rank8Y !== null && Math.abs(rank1Y - rank8Y) > 20) {
        return rank1Y < rank8Y;
      }
      if (fileAX !== null && fileHX !== null && Math.abs(fileAX - fileHX) > 20) {
        return fileAX > fileHX;
      }
    }

    return false;
  }

  function getExactGridRect(board, flipped) {
    const root = getBoardRoot(board);
    const boardRect = board.getBoundingClientRect();
    const minSq = Math.max(16, boardRect.width / 10);
    const maxSq = Math.max(24, boardRect.width / 6);

    const anchored = root.querySelectorAll('.piece, .highlight, .hint');
    for (const el of anchored) {
      for (const cls of el.classList) {
        const m = cls.match(/^square-(\d)(\d)$/);
        if (m) {
          const r = el.getBoundingClientRect();
          if (r.width >= minSq && r.width <= maxSq && r.height >= minSq && r.height <= maxSq) {
            const fileIdx = parseInt(m[1], 10) - 1;
            const rankIdx = parseInt(m[2], 10) - 1;
            if (fileIdx >= 0 && fileIdx < 8 && rankIdx >= 0 && rankIdx < 8) {
              const col = flipped ? 7 - fileIdx : fileIdx;
              const row = flipped ? rankIdx : 7 - rankIdx;
              return {
                left: r.left - col * r.width,
                top: r.top - row * r.height,
                width: r.width * 8,
                height: r.height * 8
              };
            }
          }
        }
      }
    }

    const sqEl = root.querySelector('[data-square], [data-coord]');
    if (sqEl) {
      const sqName = (sqEl.getAttribute('data-square') || sqEl.getAttribute('data-coord') || '').toLowerCase();
      if (/^[a-h][1-8]$/.test(sqName)) {
        const r = sqEl.getBoundingClientRect();
        if (r.width >= minSq && r.width <= maxSq && r.height >= minSq && r.height <= maxSq) {
          const fileIdx = FILES.indexOf(sqName[0]);
          const rankIdx = parseInt(sqName[1], 10) - 1;
          const col = flipped ? 7 - fileIdx : fileIdx;
          const row = flipped ? rankIdx : 7 - rankIdx;
          return {
            left: r.left - col * r.width,
            top: r.top - row * r.height,
            width: r.width * 8,
            height: r.height * 8
          };
        }
      }
    }

    const borderLeft = board.clientLeft || 0;
    const borderTop = board.clientTop || 0;
    const clientW = board.clientWidth || boardRect.width;
    const clientH = board.clientHeight || boardRect.height;
    const side = Math.min(clientW, clientH);
    return {
      left: boardRect.left + borderLeft,
      top: boardRect.top + borderTop,
      width: side,
      height: side
    };
  }

  function squareToClientXY(board, flipped, sq) {
    const gridRect = getExactGridRect(board, flipped);
    const fileIdx = FILES.indexOf(sq[0]);
    const rankIdx = parseInt(sq[1], 10) - 1;
    const col = flipped ? 7 - fileIdx : fileIdx;
    const row = flipped ? rankIdx : 7 - rankIdx;
    const sqW = gridRect.width / 8;
    const sqH = gridRect.height / 8;
    return {
      x: gridRect.left + col * sqW + sqW / 2,
      y: gridRect.top + row * sqH + sqH / 2,
      squareClass: `square-${fileIdx + 1}${rankIdx + 1}`,
      squareName: sq
    };
  }

  function dispatchSquareInteraction(target, clientX, clientY) {
    if (!target) return;
    const pointerOpts = {
      bubbles: true,
      cancelable: true,
      composed: true,
      view: window,
      clientX,
      clientY,
      screenX: clientX,
      screenY: clientY,
      button: 0,
      buttons: 1,
      pointerId: 1,
      pointerType: 'mouse',
      isPrimary: true
    };
    const mouseOpts = {
      bubbles: true,
      cancelable: true,
      composed: true,
      view: window,
      clientX,
      clientY,
      screenX: clientX,
      screenY: clientY,
      button: 0,
      buttons: 1
    };

    target.dispatchEvent(new PointerEvent('pointerdown', pointerOpts));
    target.dispatchEvent(new MouseEvent('mousedown', mouseOpts));
    target.dispatchEvent(new PointerEvent('pointerup', { ...pointerOpts, buttons: 0 }));
    target.dispatchEvent(new MouseEvent('mouseup', { ...mouseOpts, buttons: 0 }));
    target.dispatchEvent(new MouseEvent('click', { ...mouseOpts, buttons: 0 }));
  }

  function dispatchDragInteraction(fromTarget, toTarget, fromPos, toPos) {
    const midX = (fromPos.x + toPos.x) / 2;
    const midY = (fromPos.y + toPos.y) / 2;

    const makeMouse = (type, x, y, buttons) =>
      new MouseEvent(type, {
        bubbles: true,
        cancelable: true,
        composed: true,
        view: window,
        clientX: x,
        clientY: y,
        screenX: x,
        screenY: y,
        button: 0,
        buttons
      });

    const makePointer = (type, x, y, buttons) =>
      new PointerEvent(type, {
        bubbles: true,
        cancelable: true,
        composed: true,
        view: window,
        clientX: x,
        clientY: y,
        screenX: x,
        screenY: y,
        button: 0,
        buttons,
        pointerId: 1,
        pointerType: 'mouse',
        isPrimary: true
      });

    fromTarget.dispatchEvent(makePointer('pointerdown', fromPos.x, fromPos.y, 1));
    fromTarget.dispatchEvent(makeMouse('mousedown', fromPos.x, fromPos.y, 1));
    document.dispatchEvent(makePointer('pointermove', midX, midY, 1));
    document.dispatchEvent(makeMouse('mousemove', midX, midY, 1));
    toTarget.dispatchEvent(makePointer('pointermove', toPos.x, toPos.y, 1));
    toTarget.dispatchEvent(makeMouse('mousemove', toPos.x, toPos.y, 1));
    toTarget.dispatchEvent(makePointer('pointerup', toPos.x, toPos.y, 0));
    toTarget.dispatchEvent(makeMouse('mouseup', toPos.x, toPos.y, 0));

    try {
      const dt = new DataTransfer();
      fromTarget.dispatchEvent(new DragEvent('dragstart', { bubbles: true, cancelable: true, dataTransfer: dt }));
      toTarget.dispatchEvent(new DragEvent('dragenter', { bubbles: true, cancelable: true, dataTransfer: dt }));
      toTarget.dispatchEvent(new DragEvent('dragover', { bubbles: true, cancelable: true, dataTransfer: dt }));
      toTarget.dispatchEvent(new DragEvent('drop', { bubbles: true, cancelable: true, dataTransfer: dt }));
      fromTarget.dispatchEvent(new DragEvent('dragend', { bubbles: true, cancelable: true, dataTransfer: dt }));
    } catch (_) {}
  }

  async function executeAutoMove(board, flipped, uciMove, turn) {
    if (!uciMove || uciMove.length < 4) return;
    const fromSq = uciMove.slice(0, 2);
    const toSq = uciMove.slice(2, 4);
    const promo = uciMove.length > 4 ? uciMove[4] : null;
    const startFen = lastAnalyzedFen;

    const root = getBoardRoot(board);
    const fromPos = squareToClientXY(board, flipped, fromSq);
    const toPos = squareToClientXY(board, flipped, toSq);

    const fromTarget =
      root.querySelector(`.piece.${fromPos.squareClass}`) ||
      root.querySelector(
        `[data-square="${fromSq}"] [data-piece], [data-square="${fromSq}"] img, [data-square="${fromSq}"], [data-coord="${fromSq}"] [data-piece], [data-coord="${fromSq}"] img, [data-coord="${fromSq}"]`
      ) ||
      (!document.hidden ? document.elementFromPoint(fromPos.x, fromPos.y) : null) ||
      board;

    dispatchSquareInteraction(fromTarget, fromPos.x, fromPos.y);
    await unthrottledDelay(85);

    const toTarget =
      root.querySelector(`.piece.${toPos.squareClass}`) ||
      root.querySelector(`.${toPos.squareClass}`) ||
      root.querySelector(`[data-square="${toSq}"], [data-coord="${toSq}"]`) ||
      (!document.hidden ? document.elementFromPoint(toPos.x, toPos.y) : null) ||
      board;

    dispatchSquareInteraction(toTarget, toPos.x, toPos.y);

    await unthrottledDelay(120);
    if (lastAnalyzedFen === startFen) {
      const stillSameBoard = findBoardElement();
      if (stillSameBoard) {
        const currentCheck = extractBoardPosition(stillSameBoard, isBoardFlipped(stillSameBoard));
        if (hasOwnPieceOnSquare(currentCheck.grid, fromSq, turn)) {
          dispatchDragInteraction(fromTarget, toTarget, fromPos, toPos);
        }
      }
    }

    if (promo) {
      await unthrottledDelay(110);
      const role = LETTER_TO_ROLE[promo.toLowerCase()] || 'queen';
      const promoBtn =
        root.querySelector(`.promotion-window .promotion-piece.${turn}${promo}`) ||
        document.querySelector(`.promotion-window .promotion-piece.${turn}${promo}`) ||
        document.querySelector(`#promotion-choice piece.${role}, #promotion-choice [data-role="${role}"]`) ||
        document.querySelector(`[data-piece="${turn}${promo.toUpperCase()}"], [data-piece="${turn}${promo}"]`);
      if (promoBtn) {
        const r = promoBtn.getBoundingClientRect();
        dispatchSquareInteraction(promoBtn, r.left + r.width / 2, r.top + r.height / 2);
      }
    }
  }

  function normalizeTextToPieceCode(str) {
    if (!str) return null;
    const lower = str.toLowerCase().trim();

    const exactCode = lower.match(/\b([wb][pnbrqk])\b/);
    if (exactCode && PIECE_MAP[exactCode[1]]) return exactCode[1];

    const wordPair = lower.match(/\b(white|black|w|b)[\s_-]*(king|queen|rook|bishop|knight|pawn)\b/);
    if (wordPair) {
      const c = wordPair[1][0];
      const r = ROLE_TO_LETTER[wordPair[2]];
      if (c && r && PIECE_MAP[`${c}${r}`]) return `${c}${r}`;
    }

    const revPair = lower.match(/\b(king|queen|rook|bishop|knight|pawn)[\s_-]*(white|black|w|b)\b/);
    if (revPair) {
      const c = revPair[2][0];
      const r = ROLE_TO_LETTER[revPair[1]];
      if (c && r && PIECE_MAP[`${c}${r}`]) return `${c}${r}`;
    }

    return null;
  }

  function parsePieceCodeFromElement(el) {
    if (!el || el.classList?.contains('ghost')) return null;

    for (const cls of el.classList) {
      if (PIECE_MAP[cls]) return cls;
    }

    let cgColor = null;
    let cgRole = null;
    for (const cls of el.classList) {
      const lc = cls.toLowerCase();
      if (lc === 'white' || lc === 'w') cgColor = 'w';
      else if (lc === 'black' || lc === 'b') cgColor = 'b';
      else if (ROLE_TO_LETTER[lc]) cgRole = ROLE_TO_LETTER[lc];
    }
    if (cgColor && cgRole && PIECE_MAP[`${cgColor}${cgRole}`]) {
      return `${cgColor}${cgRole}`;
    }

    const dataColor = (el.getAttribute('data-color') || '').toLowerCase();
    const dataRole = (el.getAttribute('data-role') || el.getAttribute('data-type') || '').toLowerCase();
    if ((dataColor === 'w' || dataColor === 'b' || dataColor === 'white' || dataColor === 'black') && ROLE_TO_LETTER[dataRole]) {
      return `${dataColor[0]}${ROLE_TO_LETTER[dataRole]}`;
    }

    const attrCombined = [
      el.getAttribute('data-piece'),
      el.getAttribute('alt'),
      el.getAttribute('aria-label'),
      el.getAttribute('title')
    ]
      .filter(Boolean)
      .join(' ');
    const attrCode = normalizeTextToPieceCode(attrCombined);
    if (attrCode) return attrCode;

    const bg = window.getComputedStyle(el).backgroundImage || '';
    const src = el.getAttribute('src') || el.getAttribute('href') || el.getAttribute('xlink:href') || '';
    const urlCombined = `${bg} ${src}`.toLowerCase();
    if (urlCombined && urlCombined !== 'none ') {
      const assetMatch =
        urlCombined.match(/\/([wb][pnbrqk])(?:\.[a-z0-9]+|[_-])/i) ||
        urlCombined.match(/\b([wb][pnbrqk])\.(?:png|svg|webp|avif)\b/i) ||
        urlCombined.match(/#([wb][pnbrqk])\b/i);
      if (assetMatch && PIECE_MAP[assetMatch[1]]) return assetMatch[1];

      const wordAsset = normalizeTextToPieceCode(urlCombined.replace(/[\/._-]/g, ' '));
      if (wordAsset) return wordAsset;
    }

    if (el.children.length === 0) {
      const txt = (el.textContent || '').trim();
      if (txt.length === 1 && UNICODE_PIECES[txt]) {
        return UNICODE_PIECES[txt];
      }
    }

    return null;
  }

  function parseSquareFromElement(el, gridRect, flipped) {
    for (const cls of el.classList) {
      const m = cls.match(/^square-(\d)(\d)$/);
      if (m) {
        const fileIdx = parseInt(m[1], 10) - 1;
        const rankIdx = parseInt(m[2], 10) - 1;
        if (fileIdx >= 0 && fileIdx < 8 && rankIdx >= 0 && rankIdx < 8) {
          return { fileIdx, rankIdx, tier: 'dom-class' };
        }
      }
    }

    const sqContainer = el.closest?.('[data-square], [data-coord]');
    if (sqContainer) {
      const sqName = (sqContainer.getAttribute('data-square') || sqContainer.getAttribute('data-coord') || '').toLowerCase();
      if (/^[a-h][1-8]$/.test(sqName)) {
        const fileIdx = FILES.indexOf(sqName[0]);
        const rankIdx = parseInt(sqName[1], 10) - 1;
        return { fileIdx, rankIdx, tier: 'data-square' };
      }
    }

    const rect = el.getBoundingClientRect();
    if (rect.width > 4 && rect.height > 4 && gridRect.width > 40) {
      const sqW = gridRect.width / 8;
      const sqH = gridRect.height / 8;
      const cx = rect.left + rect.width / 2 - gridRect.left;
      const cy = rect.top + rect.height / 2 - gridRect.top;
      const col = Math.max(0, Math.min(7, Math.floor(cx / sqW)));
      const row = Math.max(0, Math.min(7, Math.floor(cy / sqH)));
      const fileIdx = flipped ? 7 - col : col;
      const rankIdx = flipped ? row : 7 - row;
      return { fileIdx, rankIdx, tier: 'geometry-asset' };
    }

    return null;
  }

  function extractBoardPosition(board, flipped) {
    const root = getBoardRoot(board);
    const gridRect = getExactGridRect(board, flipped);
    const grid = Array.from({ length: 8 }, () => Array(8).fill(null));
    const occupied = new Set();
    let usedTier = 'dom-class';

    let pieceNodes = [...root.querySelectorAll('.piece, piece:not(.ghost), [data-piece]')].filter((el) => {
      const st = window.getComputedStyle(el);
      return st.display !== 'none' && st.visibility !== 'hidden' && st.opacity !== '0';
    });

    if (pieceNodes.length === 0) {
      const sqSize = gridRect.width / 8;
      pieceNodes = [...root.querySelectorAll('img, svg, use, text, [data-square] > *, [data-coord] > *, td, div, span')].filter((el) => {
        if (el === board) return false;
        if (el.children.length > 0 && el.querySelector('img, svg, use')) return false;
        const r = el.getBoundingClientRect();
        if (r.width < sqSize * 0.35 || r.width > sqSize * 1.35) return false;
        return Boolean(parsePieceCodeFromElement(el));
      });
      usedTier = 'deep-scan';
    }

    for (const el of pieceNodes) {
      const code = parsePieceCodeFromElement(el);
      if (!code) continue;
      const sq = parseSquareFromElement(el, gridRect, flipped);
      if (!sq) continue;
      if (sq.tier !== 'dom-class') usedTier = sq.tier;
      const r = 7 - sq.rankIdx;
      const c = sq.fileIdx;
      grid[r][c] = PIECE_MAP[code];
      occupied.add(`${r},${c}`);
    }

    return { grid, pieceCount: occupied.size, detectionMethod: usedTier, gridRect };
  }

  function detectTurn(board, grid, flipped) {
    const root = getBoardRoot(board);
    const gridRect = getExactGridRect(board, flipped);

    const highlights = [...root.querySelectorAll('.highlight, square.last-move, .last-move, [class*="last-move"], [class*="lastmove"], [data-last-move]')];
    for (const hl of highlights) {
      const sq = parseSquareFromElement(hl, gridRect, flipped);
      if (!sq) continue;
      const piece = grid[7 - sq.rankIdx][sq.fileIdx];
      if (piece) {
        const movedColor = piece === piece.toUpperCase() ? 'w' : 'b';
        return movedColor === 'w' ? 'b' : 'w';
      }
    }

    const halfMoves = getHalfMoveCount();
    if (halfMoves > 0) {
      return halfMoves % 2 === 0 ? 'w' : 'b';
    }

    const bottomTurn = document.querySelector(
      '.clock-bottom.clock-player-turn, .player-bottom .clock-player-turn, .rclock-bottom.running'
    );
    const topTurn = document.querySelector(
      '.clock-top.clock-player-turn, .player-top .clock-player-turn, .rclock-top.running'
    );
    if (bottomTurn) return flipped ? 'b' : 'w';
    if (topTurn) return flipped ? 'w' : 'b';

    return 'w';
  }

  function detectGameType() {
    const host = window.location.hostname.replace(/^www\./, '');
    const path = window.location.pathname;
    if (host.includes('appassets.androidplatform.net')) {
      return 'Practice Board';
    }
    if (host.includes('chess.com')) {
      if (path.includes('/play/computer')) return 'Chess.com Bot';
      if (path.includes('/play/online') || path.includes('/game/live')) return 'Chess.com Live';
      if (path.includes('/puzzles')) return 'Chess.com Puzzle';
      if (path.includes('/analysis')) return 'Chess.com Analysis';
      return 'Chess.com';
    }
    if (host.includes('lichess.org')) {
      if (path.includes('/training')) return 'Lichess Puzzle';
      if (path.includes('/analysis')) return 'Lichess Analysis';
      return 'Lichess';
    }
    return host || 'Chess Board';
  }

  function updateCastlingAndEnPassant(grid) {
    const isStartPos =
      grid[7][4] === 'K' && grid[0][4] === 'k' &&
      grid[7][0] === 'R' && grid[7][7] === 'R' &&
      grid[0][0] === 'r' && grid[0][7] === 'r' &&
      grid[6].every((p) => p === 'P') && grid[1].every((p) => p === 'p');

    if (isStartPos) {
      movedFlags = { wk: false, wra: false, wrh: false, bk: false, bra: false, brh: false };
      enPassantSquare = '-';
      return;
    }

    if (grid[7][4] !== 'K') movedFlags.wk = true;
    if (grid[7][0] !== 'R') movedFlags.wra = true;
    if (grid[7][7] !== 'R') movedFlags.wrh = true;
    if (grid[0][4] !== 'k') movedFlags.bk = true;
    if (grid[0][0] !== 'r') movedFlags.bra = true;
    if (grid[0][7] !== 'r') movedFlags.brh = true;

    enPassantSquare = '-';
    if (prevGrid) {
      for (let f = 0; f < 8; f++) {
        if (prevGrid[6][f] === 'P' && grid[6][f] === null && grid[4][f] === 'P' && prevGrid[4][f] === null) {
          enPassantSquare = `${FILES[f]}3`;
        }
        if (prevGrid[1][f] === 'p' && grid[1][f] === null && grid[3][f] === 'p' && prevGrid[3][f] === null) {
          enPassantSquare = `${FILES[f]}6`;
        }
      }
    }
  }

  function getHalfMoveCount() {
    const moveSelectors = [
      'wc-simple-move-list [data-node]',
      'wc-simple-move-list .node',
      '.vertical-move-list .node',
      '.move-list-wrapper [data-node]',
      'l4x kwdb',
      'rm6 kwdb',
      '.tview2 move',
      '.moves move',
      '[data-ply]'
    ];
    for (const sel of moveSelectors) {
      const nodes = document.querySelectorAll(sel);
      if (nodes.length > 0) return nodes.length;
    }
    return 0;
  }

  function gridToFen(grid, turn) {
    const rows = grid.map((row) => {
      let out = '';
      let empty = 0;
      for (const cell of row) {
        if (!cell) {
          empty++;
        } else {
          if (empty > 0) {
            out += empty;
            empty = 0;
          }
          out += cell;
        }
      }
      if (empty > 0) out += empty;
      return out;
    });

    let castling = '';
    if (!movedFlags.wk && grid[7][4] === 'K') {
      if (!movedFlags.wrh && grid[7][7] === 'R') castling += 'K';
      if (!movedFlags.wra && grid[7][0] === 'R') castling += 'Q';
    }
    if (!movedFlags.bk && grid[0][4] === 'k') {
      if (!movedFlags.brh && grid[0][7] === 'r') castling += 'k';
      if (!movedFlags.bra && grid[0][0] === 'r') castling += 'q';
    }
    if (!castling) castling = '-';

    const fullMove = Math.max(1, Math.floor(getHalfMoveCount() / 2) + 1);
    return `${rows.join('/')} ${turn} ${castling} ${enPassantSquare} 0 ${fullMove}`;
  }

  function ensureOverlaySvg() {
    if (!overlaySvg) {
      overlaySvg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      overlaySvg.setAttribute('class', 'sf19-arrow-overlay');
      overlaySvg.setAttribute('viewBox', '0 0 800 800');
      overlaySvg.setAttribute('preserveAspectRatio', 'none');
      overlaySvg.setAttribute('aria-hidden', 'true');
      document.body.appendChild(overlaySvg);
    }
    syncOverlayPosition();
  }

  function syncOverlayPosition() {
    if (!overlaySvg || !currentBoard) return;
    const flipped = isBoardFlipped(currentBoard);
    const rect = getExactGridRect(currentBoard, flipped);
    if (rect.width < 100 || rect.height < 100) {
      overlaySvg.style.display = 'none';
      return;
    }
    overlaySvg.style.display = 'block';
    overlaySvg.style.left = `${rect.left}px`;
    overlaySvg.style.top = `${rect.top}px`;
    overlaySvg.style.width = `${rect.width}px`;
    overlaySvg.style.height = `${rect.height}px`;
  }

  function clearArrows() {
    latestLines = [];
    premoveLines = [];
    if (overlaySvg) {
      overlaySvg.innerHTML = '';
    }
  }

  function squareGridPos(sq, flipped) {
    const file = FILES.indexOf(sq[0]);
    const rank = parseInt(sq[1], 10) - 1;
    const col = flipped ? 7 - file : file;
    const row = flipped ? rank : 7 - rank;
    return {
      col,
      row,
      x: col * 100 + 50,
      y: row * 100 + 50
    };
  }

  function buildArrowPath(fromPos, toPos, rankIdx) {
    const dCol = toPos.col - fromPos.col;
    const dRow = toPos.row - fromPos.row;
    const isKnight =
      (Math.abs(dCol) === 1 && Math.abs(dRow) === 2) ||
      (Math.abs(dCol) === 2 && Math.abs(dRow) === 1);

    const headLen = rankIdx === 0 ? 26 : 22;
    const headWidth = rankIdx === 0 ? 20 : 16.5;
    const shaftHalf = rankIdx === 0 ? 8.5 : 6.5;

    if (isKnight) {
      const elbowX = Math.abs(dCol) === 2 ? toPos.x : fromPos.x;
      const elbowY = Math.abs(dRow) === 2 ? toPos.y : fromPos.y;

      const u1x = Math.sign(elbowX - fromPos.x);
      const u1y = Math.sign(elbowY - fromPos.y);
      const u2x = Math.sign(toPos.x - elbowX);
      const u2y = Math.sign(toPos.y - elbowY);

      const startX = fromPos.x + u1x * 20;
      const startY = fromPos.y + u1y * 20;
      const tipX = toPos.x - u2x * 4;
      const tipY = toPos.y - u2y * 4;
      const baseX = tipX - u2x * headLen;
      const baseY = tipY - u2y * headLen;

      const cross = u1x * u2y - u1y * u2x;
      const p1x = -u1y;
      const p1y = u1x;
      const p2x = -u2y;
      const p2y = u2x;

      const outerSign = cross > 0 ? 1 : -1;
      const cornerPosX = elbowX + p1x * shaftHalf - u1x * shaftHalf * outerSign;
      const cornerPosY = elbowY + p1y * shaftHalf - u1y * shaftHalf * outerSign;
      const cornerNegX = elbowX - p1x * shaftHalf + u1x * shaftHalf * outerSign;
      const cornerNegY = elbowY - p1y * shaftHalf + u1y * shaftHalf * outerSign;

      const pts = [
        `${startX + p1x * shaftHalf},${startY + p1y * shaftHalf}`,
        `${cornerPosX},${cornerPosY}`,
        `${baseX + p2x * shaftHalf},${baseY + p2y * shaftHalf}`,
        `${baseX + p2x * headWidth},${baseY + p2y * headWidth}`,
        `${tipX},${tipY}`,
        `${baseX - p2x * headWidth},${baseY - p2y * headWidth}`,
        `${baseX - p2x * shaftHalf},${baseY - p2y * shaftHalf}`,
        `${cornerNegX},${cornerNegY}`,
        `${startX - p1x * shaftHalf},${startY - p1y * shaftHalf}`
      ];
      return `M ${pts.join(' L ')} Z`;
    }

    const dx = toPos.x - fromPos.x;
    const dy = toPos.y - fromPos.y;
    const len = Math.hypot(dx, dy);
    if (len < 10) return null;

    const ux = dx / len;
    const uy = dy / len;
    const px = -uy;
    const py = ux;

    const startOffset = len <= 110 ? 22 : 20;
    const startX = fromPos.x + ux * startOffset;
    const startY = fromPos.y + uy * startOffset;
    const tipX = toPos.x - ux * 4;
    const tipY = toPos.y - uy * 4;

    const baseX = tipX - ux * headLen;
    const baseY = tipY - uy * headLen;

    const pts = [
      `${startX + px * shaftHalf},${startY + py * shaftHalf}`,
      `${baseX + px * shaftHalf},${baseY + py * shaftHalf}`,
      `${baseX + px * headWidth},${baseY + py * headWidth}`,
      `${tipX},${tipY}`,
      `${baseX - px * headWidth},${baseY - py * headWidth}`,
      `${baseX - px * shaftHalf},${baseY - py * shaftHalf}`,
      `${startX - px * shaftHalf},${startY - py * shaftHalf}`
    ];
    return `M ${pts.join(' L ')} Z`;
  }

  function formatEvalText(line) {
    if (line.scoreType === 'mate') {
      return `${line.scoreValue > 0 ? '+' : '-'}M${Math.abs(line.scoreValue)}`;
    }
    const pawns = (line.scoreValue / 100).toFixed(2);
    return line.scoreValue > 0 ? `+${pawns}` : pawns;
  }

  function renderArrows() {
    if (!currentBoard || !settings.enabled) {
      clearArrows();
      return;
    }
    ensureOverlaySvg();
    const flipped = isBoardFlipped(currentBoard);
    const colors = [
      { fill: '#10B981', stroke: '#064E3B' },
      { fill: '#38BDF8', stroke: '#0C4A6E' },
      { fill: '#F59E0B', stroke: '#78350F' }
    ];

    const svgParts = [
      `<defs>
        <filter id="sf19-shadow" x="-20%" y="-20%" width="140%" height="140%">
          <feDropShadow dx="0" dy="2" stdDeviation="2.5" flood-color="#000000" flood-opacity="0.45" />
        </filter>
      </defs>`
    ];

    if (premoveLines.length > 0) {
      premoveLines.forEach((pm, idx) => {
        const fromPos = squareGridPos(pm.from, flipped);
        const toPos = squareGridPos(pm.to, flipped);
        const pathD = buildArrowPath(fromPos, toPos, idx === 0 ? 0 : 1);
        if (pathD) {
          const op = Math.max(0.4, 0.85 - idx * 0.11);
          svgParts.push(
            `<path d="${pathD}" fill="#F43F5E" fill-opacity="${op}" stroke="#881337" stroke-width="2" stroke-dasharray="6 4" stroke-linejoin="round" filter="url(#sf19-shadow)" />`
          );
        }
      });
    }

    const linesToDraw = latestLines.slice(0, settings.multiPv);
    for (let i = linesToDraw.length - 1; i >= 0; i--) {
      const line = linesToDraw[i];
      const fromPos = squareGridPos(line.from, flipped);
      const toPos = squareGridPos(line.to, flipped);
      const pathD = buildArrowPath(fromPos, toPos, i);
      if (!pathD) continue;

      const palette = colors[i] || colors[2];
      const opacity = i === 0 ? settings.arrowOpacity : Math.max(0.38, settings.arrowOpacity - i * 0.18);

      svgParts.push(
        `<path d="${pathD}" fill="${palette.fill}" fill-opacity="${opacity}" stroke="${palette.stroke}" stroke-width="2" stroke-linejoin="round" filter="url(#sf19-shadow)" />`
      );

      if (settings.showEvalBadge && i === 0) {
        const badgeX = Math.max(26, Math.min(774, toPos.col * 100 + 74));
        const badgeY = Math.max(14, Math.min(786, toPos.row * 100 + 16));
        const label = formatEvalText(line);
        svgParts.push(
          `<g transform="translate(${badgeX}, ${badgeY})" filter="url(#sf19-shadow)">
            <rect x="-22" y="-10" width="44" height="18" rx="5" fill="#0F172A" fill-opacity="0.94" stroke="${palette.fill}" stroke-width="1.3" />
            <text x="0" y="3" text-anchor="middle" fill="#F8FAFC" font-family="ui-monospace, SFMono-Regular, monospace" font-size="10.5" font-weight="700">${label}</text>
          </g>`
        );
      }
    }

    overlaySvg.innerHTML = svgParts.join('');
    syncOverlayPosition();
  }

  function shouldAnalyzeTurn(turn, flipped) {
    if (settings.autoMove && settings.premoveMode) return true;
    if (settings.sideFilter === 'both' && !settings.autoMove) return true;
    const myColor = getMyColor(flipped);
    return turn === myColor;
  }

  function scanAndAnalyze(force = false) {
    const board = findBoardElement();
    if (!board) {
      clearArrows();
      sendToHost({ type: 'BOARD_LOST' });
      return;
    }

    if (board !== currentBoard) {
      attachBoardObservers(board);
    }

    const flipped = isBoardFlipped(board);
    const { grid, pieceCount, detectionMethod } = extractBoardPosition(board, flipped);
    if (pieceCount < 2 || !isValidBoardGrid(grid)) {
      clearArrows();
      return;
    }

    const turn = detectTurn(board, grid, flipped);
    const gridSig = grid.map((r) => r.map((c) => c || '.').join('')).join('/') + `|${flipped}|${turn}`;
    if (!force && gridSig === lastBoardSignature) {
      syncOverlayPosition();
      return;
    }

    updateCastlingAndEnPassant(grid);
    prevGrid = grid.map((r) => [...r]);
    lastBoardSignature = gridSig;

    const fen = gridToFen(grid, turn);
    const gameType = detectGameType();
    lastAnalyzedFen = fen;
    lastAnalyzedTurn = turn;
    lastAnalyzedGrid = grid.map((r) => [...r]);

    sendToHost({
      type: 'BOARD_STATE',
      state: { fen, turn, flipped, gameType, pieceCount, detectionMethod }
    });

    const active = settings.enabled || settings.autoMove;
    if (!active || !shouldAnalyzeTurn(turn, flipped)) {
      clearArrows();
      sendToHost({ type: 'STOP_ANALYSIS' });
      return;
    }

    clearArrows();
    activeRequestId = ++lastRequestId;

    const myColor = getMyColor(flipped);
    const isPremoveSearch = Boolean(settings.autoMove && settings.premoveMode && turn !== myColor);
    activeIsPremoveSearch = isPremoveSearch;

    sendToHost({
      type: 'ANALYZE_POSITION',
      requestId: activeRequestId,
      fen,
      turn,
      flipped,
      gameType,
      pieceCount,
      detectionMethod,
      depth: isPremoveSearch ? Math.min(settings.depth, 16) : settings.depth,
      movetimeSec: isPremoveSearch ? 1 : settings.movetimeSec,
      finalMoveOnly: isPremoveSearch ? true : settings.finalMoveOnly,
      multiPv: isPremoveSearch ? 1 : settings.multiPv
    });
  }

  function scheduleBoardScan(force = false) {
    const myToken = ++scanTimerToken;
    unthrottledDelay(75).then(() => {
      if (myToken === scanTimerToken) {
        scanAndAnalyze(force);
      }
    });
  }

  function attachBoardObservers(board) {
    currentBoard = board;
    if (boardObserver) boardObserver.disconnect();
    if (moveListObserver) moveListObserver.disconnect();
    if (resizeObserver) resizeObserver.disconnect();

    const root = getBoardRoot(board);
    boardObserver = new MutationObserver(() => scheduleBoardScan(false));
    boardObserver.observe(root, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['class', 'style', 'flipped', 'data-orientation', 'data-square', 'data-piece']
    });

    const moveList = document.querySelector(
      'wc-simple-move-list, .vertical-move-list, .move-list-wrapper, l4x, rm6, .tview2, .moves'
    );
    if (moveList) {
      moveListObserver = new MutationObserver(() => scheduleBoardScan(false));
      moveListObserver.observe(moveList, { childList: true, subtree: true });
    }

    resizeObserver = new ResizeObserver(() => syncOverlayPosition());
    resizeObserver.observe(board);
    ensureOverlaySvg();
  }

  window.addEventListener('scroll', syncOverlayPosition, { passive: true, capture: true });
  window.addEventListener('resize', syncOverlayPosition, { passive: true });
  window.addEventListener('popstate', () => scheduleBoardScan(true));
  window.addEventListener('hashchange', () => scheduleBoardScan(true));

  const origPushState = history.pushState;
  history.pushState = function (...args) {
    const ret = origPushState.apply(this, args);
    setTimeout(() => scheduleBoardScan(true), 250);
    return ret;
  };
  const origReplaceState = history.replaceState;
  history.replaceState = function (...args) {
    const ret = origReplaceState.apply(this, args);
    setTimeout(() => scheduleBoardScan(true), 250);
    return ret;
  };

  const bodyObserver = new MutationObserver(() => {
    if (bodyScanTimer) return;
    bodyScanTimer = setTimeout(() => {
      bodyScanTimer = null;
      const board = findBoardElement();
      if (board && board !== currentBoard) {
        lastBoardSignature = '';
        lastAutoMovedFen = '';
        lastPremovedFen = '';
        prevGrid = null;
        scheduleBoardScan(true);
      }
    }, 350);
  });
  if (document.body) {
    bodyObserver.observe(document.body, { childList: true, subtree: true });
  }

  function isValidBoardGrid(grid) {
    let whiteKings = 0;
    let blackKings = 0;
    for (let r = 0; r < 8; r++) {
      for (let c = 0; c < 8; c++) {
        const p = grid[r][c];
        if (!p) continue;
        if (p === 'K') whiteKings++;
        if (p === 'k') blackKings++;
        if ((r === 0 || r === 7) && (p === 'P' || p === 'p')) return false;
      }
    }
    return whiteKings === 1 && blackKings === 1;
  }

  sendToHost({ type: 'CONTENT_READY' });
  setTimeout(() => scanAndAnalyze(true), 250);
  setTimeout(() => {
    if (!currentBoard) scanAndAnalyze(true);
  }, 1200);
})();
