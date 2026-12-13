import { createContext } from "react";
import type { User } from "../types";

export const UserUpdateContext = createContext<((user: User) => void) | null>(
  null,
);
