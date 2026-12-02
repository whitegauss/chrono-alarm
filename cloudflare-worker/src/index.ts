import { createWorkerHandler } from "./app.ts";
import { D1StorageAdapter, type Env } from "./storage.ts";

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const storage = new D1StorageAdapter(env.DB);
    const allowedUsers = (env.ALLOWED_GITHUB_USERS ?? "")
      .split(",")
      .map((u) => u.trim())
      .filter(Boolean);

    const handler = createWorkerHandler(storage, {
      githubClientId: env.GITHUB_CLIENT_ID ?? "",
      githubClientSecret: env.GITHUB_CLIENT_SECRET ?? "",
      allowedGithubUsers: allowedUsers,
      syncApiToken: env.SYNC_API_TOKEN ?? ""
    });

    return handler(request);
  }
};
