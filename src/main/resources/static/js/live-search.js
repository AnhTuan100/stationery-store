(() => {
    'use strict';
    for (const form of document.querySelectorAll('form[data-live-search]')) {
        const input = form.elements.q;
        const status = form.querySelector('[role="status"]');
        const clear = form.querySelector('[data-search-clear]');
        let timer, request, version = 0, composing = false;

        async function search() {
            clearTimeout(timer);
            request?.abort();
            const current = ++version;
            request = new AbortController();
            const url = new URL(form.action, window.location.href);
            if (input.value) url.searchParams.set('q', input.value);
            const results = document.getElementById(form.dataset.liveSearch);
            results.setAttribute('aria-busy', 'true');
            status.textContent = 'Đang tìm…';
            status.setAttribute('role', 'status');
            try {
                const response = await fetch(url, { signal: request.signal, headers: { Accept: 'text/html' } });
                if (current !== version) return;
                if (new URL(response.url).pathname.endsWith('/login')) {
                    window.location.assign(response.url);
                    return;
                }
                if (!response.ok) throw new Error('Search failed');
                const page = new DOMParser().parseFromString(await response.text(), 'text/html');
                const updated = page.getElementById(form.dataset.liveSearch);
                if (!updated) throw new Error('Missing results');
                if (current !== version) return;
                results.replaceWith(updated);
                clear.hidden = !input.value;
                window.history.replaceState(null, '', url);
                status.textContent = 'Đã cập nhật kết quả.';
            } catch (error) {
                if (error.name !== 'AbortError' && current === version) {
                    status.setAttribute('role', 'alert');
                    status.textContent = 'Chưa tải được kết quả mới. Bạn có thể bấm Tìm kiếm để thử lại.';
                }
            } finally {
                if (current === version) document.getElementById(form.dataset.liveSearch)?.removeAttribute('aria-busy');
            }
        }
        function schedule() {
            clearTimeout(timer);
            request?.abort();
            version++;
            clear.hidden = !input.value;
            if (!composing) timer = setTimeout(search, 300);
        }
        input.addEventListener('input', schedule);
        input.addEventListener('compositionstart', () => { composing = true; schedule(); });
        input.addEventListener('compositionend', () => { composing = false; schedule(); });
        form.addEventListener('submit', event => { event.preventDefault(); search(); });
        clear.addEventListener('click', event => {
            event.preventDefault(); input.value = ''; input.focus(); search();
        });
    }
})();
