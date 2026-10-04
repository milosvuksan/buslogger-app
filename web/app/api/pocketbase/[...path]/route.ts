import { NextRequest, NextResponse } from "next/server";

const HOP_BY_HOP = new Set(["host", "connection", "content-length", "transfer-encoding", "content-encoding"]);

async function proxy(request: NextRequest, context: { params: Promise<{ path: string[] }> }) {
  const base = process.env.POCKETBASE_URL?.replace(/\/$/, "");
  if (!base) return NextResponse.json({ message: "PocketBase is not configured for this web deployment." }, { status: 503 });

  const { path } = await context.params;
  const target = new URL(`${base}/${path.join("/")}`);
  target.search = request.nextUrl.search;
  const headers = new Headers();
  request.headers.forEach((value, key) => { if (!HOP_BY_HOP.has(key.toLowerCase())) headers.set(key, value); });
  const method = request.method.toUpperCase();
  const upstream = await fetch(target, { method, headers, body: method === "GET" || method === "HEAD" ? undefined : await request.arrayBuffer(), redirect: "manual" });
  const responseHeaders = new Headers();
  upstream.headers.forEach((value, key) => { if (!HOP_BY_HOP.has(key.toLowerCase())) responseHeaders.set(key, value); });
  return new NextResponse(upstream.body, { status: upstream.status, headers: responseHeaders });
}

export const GET = proxy;
export const POST = proxy;
export const PATCH = proxy;
