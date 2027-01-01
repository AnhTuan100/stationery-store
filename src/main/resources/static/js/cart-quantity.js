(() => {
    'use strict';

    let quantityUpdate;
    let checkingOut = false;
    const invalidQuantity = 'Số lượng phải là số nguyên dương.';

    function showError(form, message) {
        const input = form.elements.quantity;
        input.value = input.dataset.savedQuantity;
        input.setAttribute('aria-invalid', 'true');
        form.querySelector('.field-error').textContent = message;
    }

    async function updateQuantity(form) {
        const input = form.elements.quantity;
        const raw = input.value.trim();
        if (!/^[0-9]+$/.test(raw) || BigInt(raw) < 1n) {
            showError(form, invalidQuantity);
            return;
        }
        if (BigInt(raw) > 9223372036854775807n) {
            showError(form, 'Số lượng vượt quá giới hạn cho phép.');
            return;
        }
        input.removeAttribute('aria-invalid');
        form.querySelector('.field-error').textContent = '';
        if (BigInt(raw) === BigInt(input.dataset.savedQuantity)) return;

        const panel = document.querySelector('#cart-panel');
        // Capture the CSRF token before disabling controls during the update.
        const body = new URLSearchParams(new FormData(form));
        panel.querySelector('#cart-update-status').textContent = 'Đang cập nhật…';
        panel.setAttribute('aria-busy', 'true');
        panel.querySelectorAll('.sales-sheet input, .sales-sheet button')
            .forEach(control => control.disabled = true);
        try {
            const response = await fetch(form.action, {
                method: 'POST', body, credentials: 'same-origin',
                headers: { Accept: 'text/html' }
            });
            if (new URL(response.url).pathname.endsWith('/login')) {
                window.location.assign(response.url);
                return false;
            }
            if (!response.ok) throw new Error('Update failed');
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            const updatedPanel = page.querySelector('#cart-panel');
            if (!updatedPanel) throw new Error('Missing cart');
            // Keep the checkout button mounted while a click moves focus out of the quantity field.
            for (const selector of ['.sales-sheet', '.sales-summary', '[name="checkoutToken"]']) {
                panel.querySelector(selector).replaceWith(updatedPanel.querySelector(selector));
            }
            const status = panel.querySelector('#cart-update-status');
            const pageError = page.querySelector('.notice-error');
            if (pageError) {
                status.setAttribute('role', 'alert');
                status.className = 'field-error';
                status.textContent = pageError.textContent;
            } else if (!panel.querySelector('[aria-invalid="true"]')) {
                status.textContent = 'Đã cập nhật giỏ hàng.';
            }
            return !pageError;
        } catch {
            // A failed response may follow a successful write to the session cart.
            // Reload authoritative totals before allowing checkout again.
            window.location.reload();
            return false;
        } finally {
            panel.removeAttribute('aria-busy');
        }
    }

    function startQuantityUpdate(form) {
        if (quantityUpdate || checkingOut) return;
        quantityUpdate = updateQuantity(form).finally(() => {
            quantityUpdate = undefined;
        });
    }

    document.addEventListener('change', event => {
        const form = event.target.closest('.cart-quantity-form');
        if (form) startQuantityUpdate(form);
    });
    document.addEventListener('submit', async event => {
        const form = event.target;
        if (form.matches('.cart-quantity-form')) {
            event.preventDefault();
            startQuantityUpdate(form);
            return;
        }
        if (!form.matches('.sales-payment')) return;
        event.preventDefault();
        if (checkingOut) return;
        checkingOut = true;
        const updated = await quantityUpdate;
        if (updated === false || document.querySelector('#cart-panel [aria-invalid="true"], #cart-update-status[role="alert"]')) {
            checkingOut = false;
            return;
        }
        form.querySelector('button[type="submit"]').disabled = true;
        form.submit();
    });
})();
