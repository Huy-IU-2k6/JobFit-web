# JobFit Frontend — React 18 + Vite + TypeScript + Tailwind CSS

## Overview

Single-Page Application (SPA) for **JobFit — Employment Agency & Smart Recruitment Platform**, built with React 18, Vite 5, strict TypeScript, Tailwind CSS (custom Deep Indigo `#1E3A8A` + Emerald `#059669` + Slate theme), React Router v6, Axios, React Hook Form + Zod, Lucide React, and React Hot Toast.

## Directory Structure

```text
src/
├── api/          # Axios client with JWT attachment & 401 refresh queue
├── components/   # Responsive AppLayout, Navbar, Hamburger Drawer, Breadcrumb, Modals, Skeletons
├── context/      # AuthContext managing session state across all 4 RBAC roles
├── pages/
│   ├── auth/     # LoginPage, RegisterPage, ProfilePage
│   └── admin/    # AdminUsersPage, AuditLogsPage
├── types/        # Shared TypeScript interfaces matching backend DTOs
└── utils/        # Validation schemas, formatting helpers, highlight utilities
```

## Local Setup & Commands

```bash
npm install
npm run dev       # Starts Vite dev server at http://localhost:5173 (proxies /api/v1 -> :8080)
npm run build     # Runs TypeScript type-check (tsc) and builds production dist/
npm run preview   # Previews production bundle locally
```
