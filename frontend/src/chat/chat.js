import { createContext, use } from 'react'

export const ChatContext = createContext(null)

/** The customer's chat, shared by the chat window and the full page. */
export const useChat = () => use(ChatContext)

export const QUICK_QUESTIONS = [
  { label: 'My balance', question: 'What is my balance?' },
  { label: 'Next EMI', question: 'When is my next EMI due?' },
  { label: 'Latest payments', question: 'Show my latest transactions' },
  { label: 'Late fee', question: 'What is the late fee for a loan?' },
  { label: 'Transfer limits', question: 'How much money can I send in one day?' },
]
