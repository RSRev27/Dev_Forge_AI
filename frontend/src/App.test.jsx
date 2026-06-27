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

  it('submits selected task type, model, and new conversation mode', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.selectOptions(screen.getByDisplayValue('Chat'), 'CODE')
    await user.clear(screen.getByPlaceholderText('Requested model'))
    await user.type(screen.getByPlaceholderText('Requested model'), 'codellama')
    await user.selectOptions(
      screen.getByDisplayValue('Continue current conversation'),
      'NEW',
    )
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Write a helper')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalledWith(
        expect.objectContaining({
          prompt: 'Write a helper',
          taskType: 'CODE',
          requestedModel: 'codellama',
          conversationMode: 'NEW_CHAT',
          conversationId: '',
        }),
      )
    })
  })

  it('keeps conversation storage unchanged when the backend omits a conversation id', async () => {
    taskApi.create.mockResolvedValueOnce({
      ...completedTask,
      id: 'queued-without-conversation',
      conversationId: '',
      status: 'QUEUED',
      result: null,
    })
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'No conversation id')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalled()
    })
    expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
  })

  it('registers workers with parsed numbers and model list', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.clear(screen.getByPlaceholderText('Worker name'))
    await user.type(screen.getByPlaceholderText('Worker name'), 'new-worker')
    await user.clear(screen.getByPlaceholderText('Host'))
    await user.type(screen.getByPlaceholderText('Host'), '127.0.0.1')
    await user.clear(screen.getByPlaceholderText('Port'))
    await user.type(screen.getByPlaceholderText('Port'), '9000')
    await user.clear(screen.getByPlaceholderText('CPU cores'))
    await user.type(screen.getByPlaceholderText('CPU cores'), '8')
    await user.clear(screen.getByPlaceholderText('RAM GB'))
    await user.type(screen.getByPlaceholderText('RAM GB'), '32')
    await user.clear(screen.getByPlaceholderText('GPU'))
    await user.type(screen.getByPlaceholderText('GPU'), 'RTX 4090')
    await user.clear(screen.getByPlaceholderText('VRAM GB'))
    await user.type(screen.getByPlaceholderText('VRAM GB'), '24')
    await user.clear(screen.getByPlaceholderText('Max tasks'))
    await user.type(screen.getByPlaceholderText('Max tasks'), '3')
    await user.clear(screen.getByPlaceholderText('Supported models, comma-separated'))
    await user.type(screen.getByPlaceholderText('Supported models, comma-separated'), 'llama3.2, tinyllama')
    await user.click(screen.getByRole('button', { name: 'Register Worker' }))

    await waitFor(() => {
      expect(workerNodeApi.register).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'new-worker',
          host: '127.0.0.1',
          port: 9000,
          cpuCores: 8,
          ramGb: 32,
          gpu: 'RTX 4090',
          vramGb: 24,
          maxConcurrentTasks: 3,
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

  it('renders empty dashboard states', async () => {
    workerNodeApi.getAll.mockResolvedValue([])
    taskApi.getAll.mockResolvedValue([])

    render(<App />)

    expect(await screen.findByText('No workers registered yet.')).toBeInTheDocument()
    expect(screen.getByText('No prompts have been submitted yet.')).toBeInTheDocument()
  })

  it('renders waiting, error, unknown worker, and fallback task details', async () => {
    workerNodeApi.getAll.mockResolvedValue([
      {
        ...worker,
        id: 'worker-with-no-models',
        name: 'minimal-worker',
        gpu: '',
        supportedModels: [],
        lastHeartbeat: null,
      },
    ])
    taskApi.getAll.mockResolvedValue([
      {
        id: 'task-waiting',
        prompt: '',
        taskType: '',
        requestedModel: '',
        assignedWorkerId: '',
        status: 'QUEUED',
        result: '',
        createdAt: 'not-a-date',
      },
      {
        id: 'task-error',
        prompt: 'Broken task',
        taskType: 'CHAT',
        requestedModel: null,
        assignedWorkerId: 'missing-worker',
        status: 'FAILED',
        result: '',
        errorMessage: 'Model failed',
        createdAt: null,
      },
    ])

    render(<App />)

    expect(await screen.findByText('minimal-worker')).toBeInTheDocument()
    expect(screen.getByText('No model list')).toBeInTheDocument()
    expect(screen.getByText('None')).toBeInTheDocument()
    expect(screen.getByText('AI task')).toBeInTheDocument()
    expect(screen.getByText('Waiting for worker output...')).toBeInTheDocument()
    expect(screen.getByText('No response was returned.')).toBeInTheDocument()
    expect(screen.getByText('Model failed')).toBeInTheDocument()
    expect(screen.getByText('Worker: Assigned worker unavailable')).toBeInTheDocument()
    expect(screen.getAllByText('Not available').length).toBeGreaterThan(0)
  })

  it('renders long task titles and tasks with missing created dates', async () => {
    const longPrompt =
      'This prompt is intentionally long enough to exercise the compact title display in the response list'
    workerNodeApi.getAll.mockResolvedValue([worker])
    taskApi.getAll.mockResolvedValue([
      {
        ...completedTask,
        id: 'task-without-date',
        prompt: 'Undated task',
        createdAt: undefined,
      },
      {
        ...completedTask,
        id: 'task-with-long-title',
        prompt: longPrompt,
        createdAt: '2026-06-26T12:01:00',
      },
    ])

    render(<App />)

    expect(await screen.findByText(`${longPrompt.slice(0, 64)}...`)).toBeInTheDocument()
    expect(screen.getAllByText('Undated task')).toHaveLength(2)
  })

  it('validates blank prompts and reports task creation failure', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))
    expect(screen.getByText('Enter a prompt before creating a task.')).toBeInTheDocument()

    taskApi.create.mockRejectedValueOnce(new Error('bad task'))
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Will fail')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    expect(await screen.findByText('Task creation failed.')).toBeInTheDocument()
  })

  it('handles heartbeat, remove, and registration failures', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('docker-ai-worker')
    await user.click(screen.getByRole('button', { name: 'Heartbeat' }))
    expect(await screen.findByText('Heartbeat sent.')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Remove' }))
    expect(await screen.findByText('Worker removed.')).toBeInTheDocument()

    workerNodeApi.heartbeat.mockRejectedValueOnce(new Error('heartbeat failed'))
    await user.click(screen.getByRole('button', { name: 'Heartbeat' }))
    expect(await screen.findByText('Heartbeat failed.')).toBeInTheDocument()

    workerNodeApi.delete.mockRejectedValueOnce(new Error('delete failed'))
    await user.click(screen.getByRole('button', { name: 'Remove' }))
    expect(await screen.findByText('Failed to remove worker.')).toBeInTheDocument()

    workerNodeApi.register.mockRejectedValueOnce(new Error('register failed'))
    await user.click(screen.getByRole('button', { name: 'Register Worker' }))
    expect(await screen.findByText('Worker registration failed. Check the form values.')).toBeInTheDocument()
  })
})
