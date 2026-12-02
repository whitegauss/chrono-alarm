# ChronoMCP Alarm

曜日固定の従来型アラームが合わない不規則なライフスタイル向けの、**日付ベース（日・週・月カレンダー切り替え）＋ AI操作対応** Androidアラームアプリ（Kotlin + Jetpack Compose）。

**Gemini・Claude・ChatGPT** のカスタムコネクタ（Remote MCP）と連携し、普段このアラームアプリを開かなくてもAIに話しかけるだけでシフトや予定に合わせたアラームを一括設定できます。

## 主な特徴

- **日付ベースのカレンダー管理（アプリ内完結）**
  - Googleカレンダーを汚さず、アプリ内だけで完結。
  - **日 / 週 / 月** の3ビューをワンタップで切り替え。
  - タイムライン上の空きセルをタップしてクイック追加、アラームカードを上下ドラッグして15分刻みで直感的に時刻移動。
- **Gemini / Claude / ChatGPT から直接操作（月額0円・Cloudflare Workers + D1）**
  - [cloudflare-worker/](cloudflare-worker/README.md) により、OAuth 2.1 + PKCE（GitHubログイン本人確認）対応の Remote MCP エンドポイント（`POST /mcp`）を提供。
  - 公開MCPツール: `list_alarms`, `set_alarm`, `batch_set_alarms`, `update_alarm`, `delete_alarm`, `clear_date_alarms`
  - Androidアプリはバックグラウンド自動同期でサーバーと双方向同期し、オフラインでもローカルの `AlarmManager` で確実に鳴動。
- **ヘッドレス `AlarmClock` Intent 対応**
  - Android標準の `ACTION_SET_ALARM` / `ACTION_SHOW_ALARMS` にも対応（画面を開かずに裏で即登録）。
- **確実なアラーム鳴動**
  - `AlarmManager.setAlarmClock()` + `BootReceiver` による再起動復元 + ロック画面フルスクリーン停止／スヌーズUI。

## ビルド & テスト

### Android アプリ
```bash
# 単体テスト実行
./gradlew testDebugUnitTest

# デバッグAPKビルド
./gradlew assembleDebug
```
生成先: `app/build/outputs/apk/debug/app-debug.apk`

### Cloudflare Worker（AI連携バックエンド）
```bash
cd cloudflare-worker
npm test
```
デプロイ・Gemini / Claude / ChatGPT との接続手順は [cloudflare-worker/README.md](cloudflare-worker/README.md) を参照してください。
