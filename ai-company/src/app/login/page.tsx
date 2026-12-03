import { redirect } from "next/navigation";
import { getSessionUser, userCount } from "@/lib/auth/session";
import { LoginForm } from "./LoginForm";

export const dynamic = "force-dynamic";
export const metadata = { title: "Sign in" };

export default async function LoginPage() {
  if (await getSessionUser()) redirect("/");
  const setup = (await userCount()) === 0;
  return (
    <div className="flex min-h-screen items-center justify-center bg-[radial-gradient(900px_500px_at_50%_-10%,rgba(245,158,11,0.12),transparent)] px-4">
      <div className="w-full max-w-sm">
        <div className="mb-6 text-center">
          <div className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-xl bg-gradient-to-br from-amber-400 to-orange-600 text-xl font-black text-white shadow-lg shadow-orange-900/40">AI</div>
          <h1 className="text-xl font-semibold text-white">AI Company Headquarters</h1>
          <p className="mt-1 text-sm text-slate-400">{setup ? "First run — create the Founder & CEO account" : "Founder & CEO sign-in"}</p>
        </div>
        <LoginForm setup={setup} />
        <p className="mt-6 text-center text-[11px] text-slate-600">Sessions are HttpOnly cookies. Credentials are hashed with scrypt. All sign-ins are audit-logged.</p>
      </div>
    </div>
  );
}
