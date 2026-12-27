(() => {
    'use strict';

    let updating = false;
    const invalidQuantity = 'Số lượng phải là số nguyên dương.';

    function showError(form, message) {
        const input = form.elements.quantity;
        input.value = input.dataset.savedQuantity;
        input.setAttribute('aria-invalid', 'true');
        form.querySelector('.field-error').textContent = message;
    }

    async function updateQuantity(form) {
        if (updating) return;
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
        const payment = panel.querySelector('[name="paymentMethodCode"]')?.value;
        // Capture the CSRF token before disabling controls during the update.
        const body = new URLSearchParams(new FormData(form));
        updating = true;
        panel.querySelector('#cart-update-status').textContent = 'Đang cập nhật…';
        panel.setAttribute('aria-busy', 'true');
        panel.querySelectorAll('input, select, button').forEach(control => control.disabled = true);
        try {
            const response = await fetch(form.action, {
                method: 'POST', body, credentials: 'same-origin',
                headers: { Accept: 'text/html' }
            });
            if (new URL(response.url).pathname.endsWith('/login')) {
                window.location.assign(response.url);
                return;
            }
            if (!response.ok) throw new Error('Update failed');
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            const updatedPanel = page.querySelector('#cart-panel');
            if (!updatedPanel) throw new Error('Missing cart');
            // Render the server's Salespoint cart, including restored quantities and errors.
            panel.replaceWith(updatedPanel);
            const paymentSelect = updatedPanel.querySelector('[name="paymentMethodCode"]');
            if (paymentSelect && payment) paymentSelect.value = payment;
            const status = updatedPanel.querySelector('#cart-update-status');
            const pageError = page.querySelector('.notice-error');
            if (pageError) {
                status.setAttribute('role', 'alert');
                status.className = 'field-error';
                status.textContent = pageError.textContent;
            } else if (!updatedPanel.querySelector('[aria-invalid="true"]')) {
                status.textContent = 'Đã cập nhật giỏ hàng.';
            }
        } catch {
            // A failed response may follow a successful write to the session cart.
            // Reload authoritative totals before allowing checkout again.
            window.location.reload();
        } finally {
            updating = false;
        }
    }

    document.addEventListener('change', event => {
        const form = event.target.closest('.cart-quantity-form');
        if (form) updateQuantity(form);
    });
    document.addEventListener('submit', event => {
        const form = event.target.closest('.cart-quantity-form');
        if (!form) return;
        event.preventDefault();
        updateQuantity(form);
    });
})();
