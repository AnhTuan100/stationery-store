(() => {
    'use strict';
    const form = document.querySelector('[data-stock-import-form]');
    if (!form) return;
    const button = form.querySelector('button[type="submit"]');
    const status = form.querySelector('[data-stock-import-status]');
    const label = button.textContent;
    let submitting = false;

    form.addEventListener('submit', event => {
        if (submitting) {
            event.preventDefault();
            return;
        }
        submitting = true;
        button.disabled = true;
        button.textContent = 'Đang ghi nhận…';
        form.setAttribute('aria-busy', 'true');
        status.hidden = false;
        status.textContent = 'Đang xử lý phiếu nhập. Vui lòng chờ kết quả.';
        // Keep inputs, CSRF and request token enabled for the native form POST.
    });

    // Back/forward may restore a cached document with a disabled submit button.
    // The server still recognizes completed request tokens after a retry.
    window.addEventListener('pageshow', () => {
        submitting = false;
        button.disabled = false;
        button.textContent = label;
        form.removeAttribute('aria-busy');
        status.textContent = '';
        status.hidden = true;
    });
})();
