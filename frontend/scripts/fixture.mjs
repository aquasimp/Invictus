// Loopback simulator for the disposable preview and integration tests only.
import { createServer } from 'node:http';
import { createServer as portProbe } from 'node:net';
import { once } from 'node:events';
import { randomBytes, createHmac, randomUUID } from 'node:crypto';

export async function previewServices() {
  const sessions = new Map(),
    refunds = new Map(),
    ats = [],
    slack = [];
  const secret = randomBytes(24).toString('hex'),
    token = randomBytes(24).toString('hex');
  const probe = portProbe().listen(0, '127.0.0.1');
  await once(probe, 'listening');
  const port = probe.address().port,
    origin = 'http://127.0.0.1:' + port;
  await new Promise((resolve) => probe.close(resolve));
  const server = createServer(async (req, res) => {
    const send = (status, data, type = 'application/json') => {
      res.writeHead(status, {
        'Content-Type': type,
        'Cache-Control': 'no-store',
        'Content-Security-Policy':
          "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'",
      });
      res.end(type === 'application/json' ? JSON.stringify(data) : data);
    };
    try {
      const path = req.url;
      const post = req.method === 'POST';
      let raw = '';
      for await (const buf of req) {
        raw += buf;
        if (raw.length > 16384) return send(413, {});
      }
      const form = new URLSearchParams(raw);
      if (req.headers.host !== new URL(base).host) return send(400, {});
      if (post && path === '/ats') {
        const timestamp = req.headers['x-invictus-timestamp'];
        const expected =
          'v1=' +
          createHmac('sha256', secret)
            .update(timestamp + '.' + raw)
            .digest('hex');
        if (
          req.headers['x-invictus-signature'] !== expected ||
          Math.abs(Date.now() / 1000 - Number(timestamp)) > 300
        )
          return send(401, {});
        const event = JSON.parse(raw);
        if (String(event.id) !== req.headers['x-invictus-event']) return send(400, {});
        ats.push(event);
        return send(200, {});
      }
      if (post && path === '/slack') {
        const { text } = JSON.parse(raw);
        if (!text) return send(400, {});
        slack.push(text);
        return send(200, 'ok', 'text/plain');
      }
      if (path.startsWith('/v1/') && req.headers.authorization !== 'Bearer preview') return send(401, {});
      if (post && path === '/v1/checkout/sessions') {
        const id = 'cs_demo_' + randomBytes(12).toString('hex');
        const back = form.get('cancel_url');
        if (
          !back.startsWith(origin + '/explore/item/job-') ||
          form.get('success_url') !== back + '?checkout=return'
        )
          return send(400, {});
        const session = {
          id,
          url: base + '/checkout/' + id,
          client_reference_id: form.get('client_reference_id'),
          amount_total: Number(form.get('line_items[0][price_data][unit_amount]')),
          currency: form.get('line_items[0][price_data][currency]'),
          mode: form.get('mode'),
          status: 'open',
          payment_status: 'unpaid',
          expires_at: Number(form.get('expires_at')),
        };
        sessions.set(id, { session, back });
        return send(200, session);
      }
      if (post && path === '/v1/refunds') {
        const intent = form.get('payment_intent');
        const order = [...sessions.values()].find(({ session }) => session.payment_intent === intent);
        if (!order || order.session.amount_total !== Number(form.get('amount'))) return send(400, {});
        if (!refunds.has(intent))
          refunds.set(intent, {
            id: 're_' + randomBytes(12).toString('hex'),
            payment_intent: intent,
            amount: order.session.amount_total,
            currency: 'inr',
            status: 'succeeded',
          });
        return send(200, refunds.get(intent));
      }
      const id = path.match(/^\/(?:v1\/checkout\/sessions|checkout)\/(cs_demo_[a-f0-9]+)(?:\/expire)?$/)?.[1];
      if (!sessions.has(id)) return send(404, {});
      const { session: s, back } = sessions.get(id);
      if (s.status === 'open' && Date.now() >= s.expires_at * 1000) s.status = 'expired';
      if (path.startsWith('/v1/')) {
        if (post && path.endsWith('/expire') && s.status === 'open') s.status = 'expired';
        return send(200, s);
      }
      if (post) {
        if (req.headers.origin !== base) return send(403, {});
        if (form.has('pay') && s.status === 'open')
          Object.assign(s, {
            status: 'complete',
            payment_status: 'paid',
            payment_intent: 'pi_' + randomUUID().replaceAll('-', ''),
          });
        res.writeHead(303, { Location: back + (s.status === 'complete' ? '?checkout=return' : '') }).end();
        return;
      }
      return send(
        200,
        `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Invictus · Demo checkout</title>
 <style>body{font:16px/1.5 system-ui;background:#f0f1ed;display:grid;place-items:center;min-height:96vh;color:#151b11}main{margin:1em;background:white;border-radius:26px;max-width:390px;padding:clamp(20px,5vw,44px)}h1{font-size:42px;margin:22px 0 0}b{font-size:13px;letter-spacing:1px}p{color:#555}button{display:block;width:100%;border:none;font:inherit;cursor:pointer;padding:14px;border-radius:22px;background:#eef0eb;margin-top:12px}button[name]{background:#d1fa76;font-weight:600}</style>
 <main><b>INVICTUS · DEMO CHECKOUT</b><h1>₹${s.amount_total / 100}</h1>One session seat<p>This local simulation takes no real payment. No card details are needed.</p>
 <form method="post">${s.status === 'open' ? '<button name="pay">Simulate payment</button>' : 'Checkout ' + s.status}<button>Return to Invictus</button></form></main></html>`,
        'text/html',
      );
    } catch {
      return send(400, {});
    }
  });
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  const base = 'http://127.0.0.1:' + server.address().port;
  server.unref();
  return {
    origin,
    port,
    token,
    ats,
    slack,
    sessions,
    refunds,
    close: () => server.close(),
    args: [
      '--server.port=' + port,
      '--invictus.stripe.origin=' + origin,
      '--invictus.preview.gateway=' + base,
      '--invictus.stripe.key=',
      '--invictus.connect.ats=' + base + '/ats',
      '--invictus.connect.secret=' + secret,
      '--invictus.connect.slack=' + base + '/slack',
      '--invictus.connect.token=' + token,
    ],
  };
}
