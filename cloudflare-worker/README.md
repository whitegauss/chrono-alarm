# ChronoMCP Cloudflare Worker (Remote MCP + GitHub OAuth 2.1 + Sync)

Muse アプリ・Gemini アプリ・OpenClaw のすべてから **月額0円（Cloudflare Workers + D1 無料枠）** で ChronoMCP Alarm を操作するためのリモートMCP＆同期サーバーです。

## 1. D1 データベース作成とスキーマ適用

```bash
cd cloudflare-worker
npm install
npx wrangler login
npx wrangler d1 create chrono-alarm-db
```

出力された `database_id` を `wrangler.toml` の `REPLACE_WITH_YOUR_D1_DATABASE_ID` に貼り付け、スキーマを適用します：

```bash
npm run db:init:remote
```

## 2. GitHub OAuth App 作成 & シークレット設定

1. GitHub の **Settings → Developer settings → OAuth Apps → New OAuth App** を開く
2. **Authorization callback URL** に `https://chrono-mcp-alarm.<あなたのサブドメイン>.workers.dev/oauth/github/callback` を設定
3. 発行された Client ID / Secret と、Androidアプリ用の同期トークン（任意のランダム文字列）を登録：

```bash
npx wrangler secret put GITHUB_CLIENT_ID
npx wrangler secret put GITHUB_CLIENT_SECRET
npx wrangler secret put SYNC_API_TOKEN
```

`wrangler.toml` の `ALLOWED_GITHUB_USERS` に自分のGitHubユーザー名を設定し、デプロイします：

```bash
npm run deploy
```

## 3. 各AIエージェント・Androidアプリへの接続

- **Androidアプリ（ChronoMCP）**:
  - 「AI連携」タブ → **クラウド同期** に `https://chrono-mcp-alarm.<あなたのサブドメイン>.workers.dev` と `SYNC_API_TOKEN` を入力してONにする（15分間隔の自動同期＋操作時即時同期）。
- **Muse アプリ**:
  - `Settings → Connectors → Add custom connector` → URL に `https://.../mcp`、Auth に **OAuth** を選択 → GitHubログインで認可。
- **Gemini アプリ**:
  - `gemini.google.com` の `Connected Services → + Custom` で同じ `https://.../mcp` を登録 → GitHubログインで認可（AndroidのGeminiアプリへ自動同期）。
- **OpenClaw**:
  ```bash
  openclaw mcp set chrono-alarm '{"url":"https://.../mcp","transport":"streamable-http","auth":"oauth"}'
  openclaw mcp login chrono-alarm
  ```
