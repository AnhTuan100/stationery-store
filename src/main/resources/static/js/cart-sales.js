(() => {
    'use strict';

    const INVALID_QUANTITY = 'Số lượng phải là số nguyên dương.';
    const OVERFLOW_QUANTITY = 'Số lượng vượt quá giới hạn cho phép.';
    const MAX_LONG = 9223372036854775807n;
    const REFRESH_INTERVAL_MS = 5000;
    const MIN_REFRESH_GAP_MS = 1500;
    const REQUEST_TIMEOUT_MS = 15000;

    function validateRawQuantity(raw) {
        if (!/^[0-9]+$/.test(raw)) {
            return INVALID_QUANTITY;
        }
        const value = BigInt(raw);
        if (value < 1n) {
            return INVALID_QUANTITY;
        }
        if (value > MAX_LONG) {
            return OVERFLOW_QUANTITY;
        }
        return null;
    }

    function showQuantityError(form, message) {
        const input = form.elements.quantity;
        input.value = input.dataset.savedQuantity || '1';
        input.setAttribute('aria-invalid', 'true');
        const errorBox = form.querySelector('.field-error');
        if (errorBox) {
            errorBox.textContent = message;
        }
        input.focus();
    }

    // Event delegation keeps validation working after live-search replaces #sales-products.
    document.addEventListener('input', event => {
        const input = event.target;
        if (!input || input.name !== 'quantity') return;
        const form = input.closest('.cart-add-form');
        if (!form) return;

        const raw = input.value.trim();
        if (validateRawQuantity(raw) === null) {
            input.dataset.savedQuantity = raw;
            input.removeAttribute('aria-invalid');
            const errorBox = form.querySelector('.field-error');
            if (errorBox) {
                errorBox.textContent = '';
            }
        }
    });

    document.addEventListener('submit', event => {
        const form = event.target.closest('.cart-add-form');
        if (!form) return;

        const input = form.elements.quantity;
        const raw = input.value.trim();
        const error = validateRawQuantity(raw);
        if (error !== null) {
            event.preventDefault();
            showQuantityError(form, error);
            return;
        }
        input.value = raw;
        input.dataset.savedQuantity = raw;
        input.removeAttribute('aria-invalid');
        const errorBox = form.querySelector('.field-error');
        if (errorBox) {
            errorBox.textContent = '';
        }
    });

    // Lightweight batch stock/status refresh per product ID without reloading search or inputs.
    const sheet = document.querySelector('[data-availability-url]');
    if (!sheet) return;
    const availabilityUrl = sheet.dataset.availabilityUrl;
    const statusBox = sheet.querySelector('[data-stock-status]');
    const refreshButton = sheet.querySelector('[data-refresh-stock]');
    const timeFormatter = new Intl.DateTimeFormat('vi-VN', {
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit'
    });

    let inFlight = false;
    let lastRefreshAt = 0;
    let lastSyncedLabel = null;
    let timerId = null;

    function setSyncSuccess(timeLabel) {
        if (!statusBox) return;
        statusBox.setAttribute('role', 'status');
        statusBox.className = 'search-status muted';
        statusBox.textContent = `Đã cập nhật tồn kho lúc ${timeLabel}.`;
    }

    function setSyncError() {
        if (!statusBox) return;
        statusBox.setAttribute('role', 'alert');
        statusBox.className = 'field-error';
        const suffix = lastSyncedLabel ? ` (lần cập nhật gần nhất lúc ${lastSyncedLabel})` : '';
        statusBox.textContent =
            `Chưa tải được tồn kho mới${suffix}. Số tồn đang hiển thị có thể đã cũ; vui lòng bấm Làm mới tồn để thử lại.`;
    }

    function updateProductRow(row, info) {
        const badge = row.querySelector('[data-stock-badge]');
        const form = row.querySelector('[data-add-form]');
        const available = info.active && info.stock > 0;

        if (badge) {
            if (!info.active) {
                badge.textContent = 'Ngừng kinh doanh';
                badge.classList.add('badge-out');
            } else if (info.stock <= 0) {
                badge.textContent = 'Hết hàng';
                badge.classList.add('badge-out');
            } else {
                badge.textContent = `Còn ${info.stock}`;
                badge.classList.remove('badge-out');
            }
        }
        if (form) {
            form.hidden = !available;
            form.querySelectorAll('input[name="quantity"], button[type="submit"]').forEach(control => {
                control.disabled = !available;
            });
        }
    }

    function scheduleNextRefresh() {
        clearTimeout(timerId);
        if (document.visibilityState !== 'visible') return;
        timerId = setTimeout(() => refreshAvailability(false), REFRESH_INTERVAL_MS);
    }

    async function refreshAvailability(force) {
        clearTimeout(timerId);
        if (inFlight) return;
        if (!force && document.visibilityState !== 'visible') return;
        if (!force && lastRefreshAt > 0 && Date.now() - lastRefreshAt < MIN_REFRESH_GAP_MS) {
            scheduleNextRefresh();
            return;
        }

        const rows = Array.from(document.querySelectorAll('#sales-products li[data-product-id]'));
        if (rows.length === 0) {
            scheduleNextRefresh();
            return;
        }

        const url = new URL(availabilityUrl, window.location.href);
        rows.forEach(row => url.searchParams.append('productIds', row.dataset.productId));

        const abortController = new AbortController();
        const timeoutId = setTimeout(() => abortController.abort(), REQUEST_TIMEOUT_MS);

        inFlight = true;
        if (refreshButton) refreshButton.disabled = true;
        try {
            const response = await fetch(url, {
                cache: 'no-store',
                credentials: 'same-origin',
                signal: abortController.signal,
                headers: { Accept: 'application/json' }
            });
            if (new URL(response.url).pathname.endsWith('/login')) {
                window.location.assign(response.url);
                return;
            }
            if (!response.ok) {
                throw new Error(`Availability refresh failed: ${response.status}`);
            }
            const data = await response.json();
            lastRefreshAt = Date.now();
            lastSyncedLabel = timeFormatter.format(new Date(lastRefreshAt));
            // Re-query current rows so results stay safe if live-search swapped the list mid-fetch.
            document.querySelectorAll('#sales-products li[data-product-id]').forEach(row => {
                const info = data[row.dataset.productId];
                if (info) {
                    updateProductRow(row, info);
                }
            });
            setSyncSuccess(lastSyncedLabel);
        } catch {
            // Keep existing display and warn that displayed stock may be stale;
            // server checkout still enforces authoritative locked stock.
            setSyncError();
        } finally {
            clearTimeout(timeoutId);
            inFlight = false;
            if (refreshButton) refreshButton.disabled = false;
            scheduleNextRefresh();
        }
    }

    document.addEventListener('visibilitychange', () => {
        clearTimeout(timerId);
        if (document.visibilityState === 'visible') {
            refreshAvailability(false);
        }
    });

    window.addEventListener('focus', () => {
        refreshAvailability(false);
    });

    window.addEventListener('online', () => {
        refreshAvailability(true);
    });

    document.addEventListener('click', event => {
        if (event.target.closest('[data-refresh-stock]')) {
            refreshAvailability(true);
        }
    });

    scheduleNextRefresh();
})();