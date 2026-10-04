import BusPlatform from "./components/BusPlatform";

export const metadata = {
  title: "Find My Bus · Public transit logbooks",
  description: "Discover public bus-spotting statistics and keep your own transport logbook.",
};

export default function Home() {
  return <BusPlatform />;
}
