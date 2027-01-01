(() => {
    'use strict';
    const control = document.querySelector('[data-inventory-live]');
    if (!control) return;
    const status = control.querySelector('[role="status"]');
    const button = control.querySelector('[data-stock-refresh]');
    const targets = control.dataset.targets.split(',');
    let timer, loading = false;

    async function refresh() {
        clearTimeout(timer);
        if (loading || document.hidden) return;
        loading = true;
        button.disabled = true;
        const abort = new AbortController();
        const timeout = setTimeout(() => abort.abort(), 15000);
        try {
            const response = await fetch(control.dataset.url, {
                cache: 'no-store', signal: abort.signal, headers: { Accept: 'text/html', 'X-Requested-With': 'XMLHttpRequest' }
            });
            if (new URL(response.url).pathname.endsWith('/login')) {
                window.location.assign(response.url);
                return;
            }
            if (!response.ok) throw new Error('Stock refresh failed');
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            const replacements = targets.map(id => [document.getElementById(id), page.getElementById(id)]);
            if (replacements.some(([old, updated]) => !old || !updated)) throw new Error('Missing stock snapshot');
            replacements.forEach(([old, updated]) => old.replaceWith(updated));
            status.setAttribute('role', 'status');
            status.textContent = 'Đã cập nhật lúc ' + new Intl.DateTimeFormat('vi-VN', {
                hour: '2-digit', minute: '2-digit', second: '2-digit'
            }).format(new Date()) + '.';
        } catch {
            status.setAttribute('role', 'alert');
            status.textContent = 'Chưa tải được tồn kho mới. Số đang hiển thị có thể đã cũ; vui lòng thử làm mới.';
        } finally {
            clearTimeout(timeout);
            loading = false;
            button.disabled = false;
            if (!document.hidden) timer = setTimeout(refresh, 5000);
        }
    }
    button.addEventListener('click', refresh);
    document.addEventListener('visibilitychange', () => {
        clearTimeout(timer);
        if (!document.hidden) refresh();
    });
    window.addEventListener('online', refresh);
    timer = setTimeout(refresh, 5000);
})();
