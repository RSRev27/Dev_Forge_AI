import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import App from './App'
import { taskApi, workerNodeApi } from './api/api'

vi.mock('./api/api', () => ({
  taskApi: {
    getAll: vi.fn(),
    create: vi.fn(),
  },
  workerNodeApi: {
    getAll: vi.fn(),
    register: vi.fn(),
    heartbeat: vi.fn(),
    delete: vi.fn(),
  },
}))

const worker = {
  id: 'internal-worker-id',
  name: 'docker-ai-worker',
  status: 'ONLINE',
  cpuCores: 4,
  ramGb: 16,
  gpu: 'NONE',
  vramGb: 0,
  supportedModels: ['llama3.2'],
  currentLoad: 0,
  maxConcurrentTasks: 1,
  lastHeartbeat: '2026-06-26T12:00:00',
}

const completedTask = {
  id: 'internal-task-id',
  conversationId: 'internal-conversation-id',
  prompt: 'Explain Spring Boot',
  taskType: 'CHAT',
  requestedModel: 'llama3.2',
  assignedWorkerId: worker.id,
  status: 'COMPLETED',
  result: 'Spring Boot makes Java services easier to configure and run.',
  createdAt: '2026-06-26T12:00:00',
  completedAt: '2026-06-26T12:00:10',
}

describe('App', () => {
  beforeEach(() => {
    localStorage.clear()
    workerNodeApi.getAll.mockResolvedValue([worker])
    taskApi.getAll.mockResolvedValue([completedTask])
    workerNodeApi.register.mockResolvedValue(worker)
    workerNodeApi.heartbeat.mockResolvedValue(worker)
    workerNodeApi.delete.mockResolvedValue(null)
    taskApi.create.mockResolvedValue({
      ...completedTask,
      id: 'new-task-id',
      conversationId: 'new-conversation-id',
      status: 'QUEUED',
      result: null,
    })
  })

  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it('renders workers and readable task responses without exposing internal ids', async () => {
    render(<App />)

    expect(await screen.findByText('docker-ai-worker')).toBeInTheDocument()
    expect(screen.getByText('Spring Boot makes Java services easier to configure and run.')).toBeInTheDocument()
    expect(screen.getByText('Worker: docker-ai-worker')).toBeInTheDocument()
    expect(screen.queryByText('internal-worker-id')).not.toBeInTheDocument()
    expect(screen.queryByText('internal-task-id')).not.toBeInTheDocument()
    expect(screen.queryByText('internal-conversation-id')).not.toBeInTheDocument()
  })

  it('submits a prompt and stores conversation id internally', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'What is DevForge AI?')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalledWith(
        expect.objectContaining({
          prompt: 'What is DevForge AI?',
          taskType: 'CHAT',
          requestedModel: 'llama3.2',
          conversationMode: 'NEW_CHAT',
          conversationId: '',
        }),
      )
    })
    expect(localStorage.getItem('devforge.currentConversationId')).toBe('new-conversation-id')
    expect(screen.queryByText('new-conversation-id')).not.toBeInTheDocument()
  })

  it('continues an existing conversation when selected', async () => {
    localStorage.setItem('devforge.currentConversationId', 'stored-conversation-id')
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Continue this')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalledWith(
        expect.objectContaining({
          conversationMode: 'SAME_CHAT',
          conversationId: 'stored-conversation-id',
        }),
      )
    })
  })

  it('registers workers with parsed numbers and model list', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.clear(screen.getByPlaceholderText('Worker name'))
    await user.type(screen.getByPlaceholderText('Worker name'), 'new-worker')
    await user.clear(screen.getByPlaceholderText('Supported models, comma-separated'))
    await user.type(screen.getByPlaceholderText('Supported models, comma-separated'), 'llama3.2, tinyllama')
    await user.click(screen.getByRole('button', { name: 'Register Worker' }))

    await waitFor(() => {
      expect(workerNodeApi.register).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'new-worker',
          port: 8001,
          cpuCores: 4,
          ramGb: 16,
          vramGb: 6,
          maxConcurrentTasks: 1,
          supportedModels: ['llama3.2', 'tinyllama'],
        }),
      )
    })
  })

  it('shows dashboard refresh errors cleanly', async () => {
    workerNodeApi.getAll.mockRejectedValueOnce(new Error('offline'))

    render(<App />)

    expect(await screen.findByText('Unable to refresh dashboard. Check that the backend is running.')).toBeInTheDocument()
  })
})
