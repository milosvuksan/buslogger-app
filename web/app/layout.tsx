import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Find My Bus",
  description: "A self-hosted dashboard for public transit sightings and personal bus statistics.",
  icons: { icon: "/favicon.svg", shortcut: "/favicon.svg" },
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return <html lang="en"><body>{children}</body></html>;
}
