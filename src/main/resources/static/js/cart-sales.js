(() => {
    'use strict';

    const INVALID_QUANTITY = 'Số lượng phải là số nguyên dương.';
    const OVERFLOW_QUANTITY = 'Số lượng vượt quá giới hạn cho phép.';
    const MAX_LONG = 9223372036854775807n;
    const REFRESH_INTERVAL_MS = 5000;
    const MIN_REFRESH_GAP_MS = 1500;
    const REQUEST_TIMEOUT_MS = 15000;
    let addingToCart = false;
    let requestedCartUrl;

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

    // Event delegation keeps validation working after live-search or sync updates #sales-products.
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
        event.preventDefault();
        if (addingToCart) return;

        const input = form.elements.quantity;
        const raw = input.value.trim();
        const error = validateRawQuantity(raw);
        if (error !== null) {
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
        addToCart(form);
    });

    document.addEventListener('click', event => {
        const link = event.target.closest('[data-open-cart]');
        if (!addingToCart || !link || event.button !== 0
                || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
        event.preventDefault();
        requestedCartUrl = link.href;
    });

    async function addToCart(form) {
        const notices = document.querySelector('#sales-cart-notices');
        const button = form.querySelector('button[type="submit"]');
        const body = new URLSearchParams(new FormData(form));
        addingToCart = true;
        button.disabled = true;
        notices.textContent = 'Đang thêm sản phẩm vào giỏ…';
        try {
            const response = await fetch(form.action, {
                method: 'POST', body, credentials: 'same-origin',
                headers: { Accept: 'text/html' }, signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS)
            });
            if (new URL(response.url).pathname.endsWith('/login')) {
                window.location.assign(response.url);
                return;
            }
            if (!response.ok) throw new Error('Cannot add to cart');
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            const updatedNotices = page.querySelector('#sales-cart-notices');
            const updatedSummary = page.querySelector('.sales-receipt .sales-summary');
            const updatedCartLink = page.querySelector('.sales-cart-link');
            if (!updatedNotices || !updatedSummary || !updatedCartLink) throw new Error('Missing cart summary');
            notices.replaceChildren(...updatedNotices.childNodes);
            document.querySelector('.sales-receipt .sales-summary').replaceWith(updatedSummary);
            document.querySelector('.sales-cart-link').textContent = updatedCartLink.textContent;
            if (requestedCartUrl && notices.querySelector('.notice-success')) {
                window.location.assign(requestedCartUrl);
            }
        } catch {
            // The server may have saved the item before the response failed.
            window.location.reload();
        } finally {
            addingToCart = false;
            requestedCartUrl = undefined;
            button.disabled = form.hidden;
        }
    }

    // Live sales-product synchronization using server-rendered fragment and in-place DOM patching.
    const sheet = document.querySelector('[data-products-url]');
    if (!sheet) return;
    const productsUrl = sheet.dataset.productsUrl;
    const statusBox = sheet.querySelector('[data-stock-status]');
    const refreshButton = sheet.querySelector('[data-refresh-stock]');
    const searchForm = sheet.querySelector('form[data-live-search="sales-products"]');
    const searchInput = searchForm ? searchForm.elements.q : null;
    const clearSearchLink = searchForm ? searchForm.querySelector('[data-search-clear]') : null;
    const timeFormatter = new Intl.DateTimeFormat('vi-VN', {
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit'
    });

    let inFlight = false;
    let lastRefreshAt = 0;
    let lastSyncedLabel = null;
    let timerId = null;
    let syncGeneration = 0;
    let activeController = null;
    let composing = false;

    function currentQuery() {
        return searchInput ? searchInput.value : '';
    }

    function setSyncSuccess(timeLabel) {
        if (!statusBox) return;
        statusBox.setAttribute('role', 'status');
        statusBox.className = 'search-status muted';
        statusBox.textContent = `Đã cập nhật lúc ${timeLabel}.`;
    }

    function setSyncError() {
        if (!statusBox) return;
        statusBox.setAttribute('role', 'alert');
        statusBox.className = 'field-error';
        const suffix = lastSyncedLabel ? ` (lần cập nhật gần nhất lúc ${lastSyncedLabel})` : '';
        statusBox.textContent =
            `Chưa tải được dữ liệu bán hàng mới${suffix}. Tồn kho và giá đang hiển thị có thể đã cũ; vui lòng bấm Làm mới tồn để thử lại.`;
    }
    /**
     * Updates stock badge and add-to-cart form availability on an existing row
     * without replacing the DOM node or losing the staff member's draft quantity input.
     */
    /**
     * Synchronizes displayed product metadata (name, brand, price, unit), stock badge,
     * and form availability on an existing row without replacing the form or losing draft input.
     */
    function syncExistingRow(existingRow, incomingRow) {
        const existingNameBlock = existingRow.querySelector('.sales-product-name');
        const incomingNameBlock = incomingRow.querySelector('.sales-product-name');
        if (existingNameBlock && incomingNameBlock
            && existingNameBlock.innerHTML !== incomingNameBlock.innerHTML) {
            existingNameBlock.replaceWith(document.importNode(incomingNameBlock, true));
        }

        const existingPriceBlock = existingRow.querySelector('.sales-product-price');
        const incomingPriceBlock = incomingRow.querySelector('.sales-product-price');
        if (existingPriceBlock && incomingPriceBlock
            && existingPriceBlock.innerHTML !== incomingPriceBlock.innerHTML) {
            existingPriceBlock.replaceWith(document.importNode(incomingPriceBlock, true));
        }

        const existingForm = existingRow.querySelector('[data-add-form]');
        const incomingForm = incomingRow.querySelector('[data-add-form]');
        if (existingForm && incomingForm) {
            const available = !incomingForm.hidden;
            existingForm.hidden = !available;
            existingForm.querySelectorAll('input[name="quantity"], button[type="submit"]').forEach(control => {
                control.disabled = !available;
            });
            const existingQty = existingForm.querySelector('input[name="quantity"]');
            const incomingQty = incomingForm.querySelector('input[name="quantity"]');
            if (existingQty && incomingQty) {
                const updatedLabel = incomingQty.getAttribute('aria-label');
                if (updatedLabel && existingQty.getAttribute('aria-label') !== updatedLabel) {
                    existingQty.setAttribute('aria-label', updatedLabel);
                }
            }
        }
    }

    function patchSalesProducts(incomingContainer) {
        const currentContainer = document.getElementById('sales-products');
        if (!currentContainer) return;

        const currentList = currentContainer.querySelector('ul.sales-list');
        const incomingList = incomingContainer.querySelector('ul.sales-list');

        if (!currentList || !incomingList) {
            currentContainer.replaceWith(document.importNode(incomingContainer, true));
            return;
        }

        const focusedInput = currentList.contains(document.activeElement)
        && document.activeElement.tagName === 'INPUT'
            ? document.activeElement
            : null;
        const selectionStart = focusedInput ? focusedInput.selectionStart : null;
        const selectionEnd = focusedInput ? focusedInput.selectionEnd : null;

        const existingById = new Map();
        currentList.querySelectorAll(':scope > li[data-product-id]').forEach(row => {
            existingById.set(row.dataset.productId, row);
        });

        const incomingRows = Array.from(incomingList.querySelectorAll(':scope > li[data-product-id]'));
        const activeIds = new Set(incomingRows.map(row => row.dataset.productId));

        // Remove discontinued/non-matching rows first so remaining rows stay in place without losing focus.
        existingById.forEach((row, productId) => {
            if (!activeIds.has(productId)) {
                row.remove();
                existingById.delete(productId);
            }
        });

        incomingRows.forEach((incomingRow, index) => {
            const productId = incomingRow.dataset.productId;
            const existingRow = existingById.get(productId);
            let targetRow;

            if (existingRow) {
                syncExistingRow(existingRow, incomingRow);
                targetRow = existingRow;
            } else {
                targetRow = document.importNode(incomingRow, true);
            }

            const currentAtIndex = currentList.children[index];
            if (currentAtIndex !== targetRow) {
                currentList.insertBefore(targetRow, currentAtIndex || null);
            }
        });

        if (focusedInput && currentList.contains(focusedInput) && !focusedInput.disabled
            && document.activeElement !== focusedInput) {
            focusedInput.focus();
            if (selectionStart !== null && selectionEnd !== null) {
                try {
                    focusedInput.setSelectionRange(selectionStart, selectionEnd);
                } catch {
                    // Ignore for input types that do not support selection ranges.
                }
            }
        }
    }

    function scheduleNextRefresh() {
        clearTimeout(timerId);
        if (document.visibilityState !== 'visible') return;
        timerId = setTimeout(() => refreshSalesProducts(false), REFRESH_INTERVAL_MS);
    }

    function invalidateOngoingSync() {
        syncGeneration++;
        activeController?.abort();
        scheduleNextRefresh();
    }

    async function refreshSalesProducts(force) {
        clearTimeout(timerId);
        if (inFlight) return;
        if (!force && document.visibilityState !== 'visible') return;

        const container = document.getElementById('sales-products');
        if (!force && (composing || container?.getAttribute('aria-busy') === 'true')) {
            scheduleNextRefresh();
            return;
        }
        if (!force && lastRefreshAt > 0 && Date.now() - lastRefreshAt < MIN_REFRESH_GAP_MS) {
            scheduleNextRefresh();
            return;
        }

        const queryAtStart = currentQuery();
        const requestGeneration = syncGeneration;
        const url = new URL(productsUrl, window.location.href);
        if (queryAtStart) {
            url.searchParams.set('q', queryAtStart);
        }

        const abortController = new AbortController();
        let timedOut = false;
        const timeoutId = setTimeout(() => {
            timedOut = true;
            abortController.abort();
        }, REQUEST_TIMEOUT_MS);

        activeController = abortController;
        inFlight = true;
        if (refreshButton) refreshButton.disabled = true;
        try {
            const response = await fetch(url, {
                cache: 'no-store',
                credentials: 'same-origin',
                signal: abortController.signal,
                headers: { Accept: 'text/html' }
            });
            if (requestGeneration !== syncGeneration || currentQuery() !== queryAtStart) {
                return;
            }
            if (new URL(response.url).pathname.endsWith('/login')) {
                window.location.assign(response.url);
                return;
            }
            if (!response.ok) {
                throw new Error(`Sales products refresh failed: ${response.status}`);
            }
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            const incomingContainer = page.getElementById('sales-products');
            if (!incomingContainer) {
                throw new Error('Missing sales products fragment');
            }
            if (requestGeneration !== syncGeneration || currentQuery() !== queryAtStart) {
                return;
            }

            patchSalesProducts(incomingContainer);
            lastRefreshAt = Date.now();
            lastSyncedLabel = timeFormatter.format(new Date(lastRefreshAt));
            setSyncSuccess(lastSyncedLabel);
        } catch {
            // Ignore aborts triggered by a newer user search; report genuine network/server/timeout failures.
            if (!timedOut && requestGeneration !== syncGeneration) {
                return;
            }
            setSyncError();
        } finally {
            clearTimeout(timeoutId);
            if (activeController === abortController) {
                activeController = null;
                inFlight = false;
                if (refreshButton) refreshButton.disabled = false;
            }
            scheduleNextRefresh();
        }
    }

    if (searchInput) {
        searchInput.addEventListener('input', invalidateOngoingSync);
        searchInput.addEventListener('compositionstart', () => {
            composing = true;
            invalidateOngoingSync();
        });
        searchInput.addEventListener('compositionend', () => {
            composing = false;
            invalidateOngoingSync();
        });
    }
    if (searchForm) {
        searchForm.addEventListener('submit', invalidateOngoingSync);
    }
    if (clearSearchLink) {
        clearSearchLink.addEventListener('click', invalidateOngoingSync);
    }

    document.addEventListener('visibilitychange', () => {
        clearTimeout(timerId);
        if (document.visibilityState === 'visible') {
            refreshSalesProducts(false);
        }
    });

    window.addEventListener('focus', () => {
        refreshSalesProducts(false);
    });

    window.addEventListener('online', () => {
        refreshSalesProducts(true);
    });

    document.addEventListener('click', event => {
        if (event.target.closest('[data-refresh-stock]')) {
            refreshSalesProducts(true);
        }
    });

    scheduleNextRefresh();
})();
