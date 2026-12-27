(() => {
    'use strict';

    const INVALID_QUANTITY = 'Số lượng phải là số nguyên dương.';
    const OVERFLOW_QUANTITY = 'Số lượng vượt quá giới hạn cho phép.';
    const MAX_LONG = 9223372036854775807n;
    const REFRESH_INTERVAL_MS = 8000;
    const MIN_REFRESH_GAP_MS = 1500;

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
    let inFlight = false;
    let lastRefreshAt = 0;
    let timerId = null;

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

    async function refreshAvailability(force) {
        if (inFlight) return;
        if (!force && document.visibilityState !== 'visible') return;
        if (!force && Date.now() - lastRefreshAt < MIN_REFRESH_GAP_MS) return;

        const rows = Array.from(document.querySelectorAll('#sales-products li[data-product-id]'));
        if (rows.length === 0) return;

        const url = new URL(availabilityUrl, window.location.href);
        rows.forEach(row => url.searchParams.append('productIds', row.dataset.productId));

        inFlight = true;
        try {
            const response = await fetch(url, {
                credentials: 'same-origin',
                headers: { Accept: 'application/json' }
            });
            if (new URL(response.url).pathname.endsWith('/login')) {
                window.location.assign(response.url);
                return;
            }
            if (!response.ok) return;
            const data = await response.json();
            lastRefreshAt = Date.now();
            // Re-query current rows so results stay safe if live-search swapped the list mid-fetch.
            document.querySelectorAll('#sales-products li[data-product-id]').forEach(row => {
                const info = data[row.dataset.productId];
                if (info) {
                    updateProductRow(row, info);
                }
            });
        } catch {
            // Keep existing display silently; server checkout still enforces authoritative stock.
        } finally {
            inFlight = false;
        }
    }

    function scheduleNextRefresh() {
        clearTimeout(timerId);
        if (document.visibilityState !== 'visible') return;
        timerId = setTimeout(async () => {
            await refreshAvailability(false);
            scheduleNextRefresh();
        }, REFRESH_INTERVAL_MS);
    }

    document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'visible') {
            refreshAvailability(false).then(scheduleNextRefresh);
        } else {
            clearTimeout(timerId);
        }
    });

    window.addEventListener('focus', () => {
        refreshAvailability(false);
    });

    document.addEventListener('click', event => {
        if (event.target.closest('[data-refresh-stock]')) {
            refreshAvailability(true);
        }
    });

    scheduleNextRefresh();
})();