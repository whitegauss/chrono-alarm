# ChronoMCP Cloudflare Worker (Gemini / Claude / ChatGPT 対応 MCP + 同期サーバー)

**Gemini・Claude・ChatGPT** の公式カスタムコネクタ（Remote MCP）から **月額0円（Cloudflare Workers + D1 無料枠）** で ChronoMCP Alarm を操作するためのリモートMCP＆同期サーバーです。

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
3. 発行された Client ID / Secret と、Androidアプリ用の同期キー（任意のランダム文字列）を登録：

```bash
npx wrangler secret put GITHUB_CLIENT_ID
npx wrangler secret put GITHUB_CLIENT_SECRET
npx wrangler secret put SYNC_API_TOKEN
```

`wrangler.toml` の `ALLOWED_GITHUB_USERS` に自分のGitHubユーザー名を設定し、デプロイします：

```bash
npm run deploy
```

## 3. 各AIアプリ & Androidアプリへの接続

### Androidアプリ（ChronoMCP）
- 「AI連携」タブ → **接続先サーバー URL** に `https://chrono-mcp-alarm.<あなたのサブドメイン>.workers.dev`、**同期キー** に `SYNC_API_TOKEN` を入力して **自動クラウド同期** をONにします。

### Gemini（Google）
1. ブラウザで `gemini.google.com` を開き、**設定 → 連携サービス（Connected Services） → カスタムアプリ追加** を選択
2. URL に `https://chrono-mcp-alarm.<あなたのサブドメイン>.workers.dev/mcp` を入力し、OAuth で GitHub ログインを認可
3. 同じ Google アカウントの Android 版 Gemini アプリへ自動同期されます

### Claude（Anthropic）
1. `claude.ai` の **設定 → コネクタ → カスタムコネクタを追加** を選択
2. リモートMCPサーバーURL に `https://chrono-mcp-alarm.<あなたのサブドメイン>.workers.dev/mcp` を入力し、OAuth で GitHub ログインを認可
3. Claude の Web / モバイルアプリからそのまま操作できます

### ChatGPT（OpenAI）
1. ChatGPT の **設定 → アプリとコネクタ → カスタムコネクタを作成** を選択
2. MCP サーバーURL に `https://chrono-mcp-alarm.<あなたのサブドメイン>.workers.dev/mcp`（認証: OAuth）を設定して GitHub ログインを認可
3. ChatGPT から「今週の火木は6時半、金曜は休みだから消して」のように指示できます
