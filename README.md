# ChronoMCP Alarm

曜日固定の従来型アラームが合わない不規則なライフスタイル向けの、**日付ベース（日・週・月カレンダー切り替え）＋ 組み込み MCP サーバー内蔵** Androidアラームアプリ（Kotlin + Jetpack Compose）。

## 主な特徴

- **日付ベースのカレンダー管理（アプリ内完結）**
  - Googleカレンダーを汚さず、アプリ内だけで完結。
  - **日 / 週 / 月** の3ビューをワンタップで切り替え。
  - タイムライン上の空きセルをタップしてクイック追加、アラームカードを上下ドラッグして15分刻みで直感的に時刻移動。
- **端末内 組み込み MCP サーバー（外部サーバー不要・維持費0円）**
  - Ktor CIO による **Streamable HTTP (`POST /mcp`, JSON-RPC 2.0)** + Bearerトークン認証をアプリ内に内蔵。
  - スマホ再起動時の自動起動に対応し、普段アプリを開かずにAIエージェント（OpenClaw 等）から日付指定で一括操作可能。
  - 公開MCPツール: `list_alarms`, `set_alarm`, `batch_set_alarms`, `update_alarm`, `delete_alarm`, `clear_date_alarms`
- **ヘッドレス `AlarmClock` Intent 対応**
  - Android標準の `ACTION_SET_ALARM` / `ACTION_SHOW_ALARMS` に対応（`EXTRA_SKIP_UI` 時は画面を開かずに裏で即登録）。
- **確実なアラーム鳴動**
  - `AlarmManager.setAlarmClock()` + `BootReceiver` による再起動復元 + ロック画面フルスクリーン停止／スヌーズUI。

## ビルド & テスト

```bash
# 単体テスト実行
./gradlew testDebugUnitTest

# デバッグAPKビルド
./gradlew assembleDebug
```

生成先: `app/build/outputs/apk/debug/app-debug.apk`

## MCP 接続方式（2通りから選択可能）

1. **クラウドMCP同期（Muse / Gemini / OpenClaw すべて対応・月額0円）**
   - [cloudflare-worker/](cloudflare-worker/README.md) を Cloudflare Workers + D1（無料枠）へデプロイすると、GitHub OAuth 2.1 対応の公開 HTTPS MCP エンドポイント（`https://.../mcp`）が使えます。
   - Androidアプリの「AI連携」タブに Worker URL と `SYNC_API_TOKEN` を設定すれば、15分間隔の自動バックグラウンド同期でローカル `AlarmManager` へ反映されます。
2. **端末内ローカルMCPサーバー（Wi-Fi / Tailscale 経由・外部サーバー不要）**
   - アプリ内の「AI連携」タブで端末内MCPサーバーをONにし、表示されたURLとBearerトークンを使用します。

```bash
curl -X POST http://<端末のIP>:8765/mcp \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <TOKEN>" \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"set_alarm","arguments":{"date":"2026-12-03","time":"06:30","label":"早番"}}}'
```
