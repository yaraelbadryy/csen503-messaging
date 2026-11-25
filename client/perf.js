// Owner: Mahmoud
// Latency test for the performance evaluation.
// Sends N messages to the open conversation and times how long each takes to come back through the server.
// Phones' clocks are not synchronized, so we use ONE clock: the sender times its own copy
// (sender -> server -> recipients; the server sends the sender's copy last).
// 1-to-1 test: open the chat with yourself. Group test: open #team.

const Perf = {
    sentAt: new Map(),
    results: [],
    expected: 0,

    run(n = 20) {
        if (!state.current) {
            document.getElementById('perfResult').textContent = 'Open a chat first';
            return;
        }
        this.sentAt.clear();
        this.results = [];
        this.expected = n;
        document.getElementById('perfResult').textContent = 'Running...';
        for (let i = 0; i < n; i++) {
            setTimeout(() => {
                const id = sendChat(state.current, 'perf ' + i);
                this.sentAt.set(id, performance.now());
            }, i * 300);
        }
    },

    onMessage(msg) {
        if (!this.sentAt.has(msg.msgId)) return;
        this.results.push(performance.now() - this.sentAt.get(msg.msgId));
        this.sentAt.delete(msg.msgId);
        if (this.results.length === this.expected) this.showResult();
    },

    showResult() {
        const avg = this.results.reduce((a, b) => a + b, 0) / this.results.length;
        const min = Math.min(...this.results);
        const max = Math.max(...this.results);
        const way = transport === HttpTransport ? 'Way 2 (HTTP)' : 'Way 1 (WebSocket)';
        document.getElementById('perfResult').textContent =
            way + ': avg ' + avg.toFixed(1) + ' ms, min ' + min.toFixed(1) + ' ms, max ' + max.toFixed(1) + ' ms';
    },
};

document.getElementById('perfBtn').addEventListener('click', () => Perf.run());
