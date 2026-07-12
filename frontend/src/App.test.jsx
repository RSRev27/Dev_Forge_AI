import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import App from './App'
import { conversationApi, taskApi, workerNodeApi } from './api/api'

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
  conversationApi: {
    getAll: vi.fn(),
    getById: vi.fn(),
    rename: vi.fn(),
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

const conversationSummary = {
  id: 'internal-conversation-id',
  title: 'Explain Spring Boot',
  messageCount: 1,
  lastActivityAt: '2026-06-26T12:00:10',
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

function selectTab(name) {
  return screen.getByRole('button', { name })
}

describe('App', () => {
  beforeEach(() => {
    localStorage.clear()
    workerNodeApi.getAll.mockResolvedValue([worker])
    taskApi.getAll.mockResolvedValue([completedTask])
    conversationApi.getAll.mockResolvedValue([conversationSummary])
    conversationApi.getById.mockResolvedValue({
      id: conversationSummary.id,
      title: conversationSummary.title,
      tasks: [completedTask],
    })
    workerNodeApi.register.mockResolvedValue(worker)
    workerNodeApi.heartbeat.mockResolvedValue(worker)
    workerNodeApi.delete.mockResolvedValue(null)
    conversationApi.rename.mockResolvedValue({ ...conversationSummary, title: 'Renamed' })
    conversationApi.delete.mockResolvedValue(null)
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
    vi.restoreAllMocks()
  })

  it('restores the last-selected conversation and renders its thread without exposing internal ids', async () => {
    localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
    render(<App />)

    expect(await screen.findByText('Spring Boot makes Java services easier to configure and run.')).toBeInTheDocument()
    expect(within(screen.getByRole('complementary')).getByText('Explain Spring Boot')).toBeInTheDocument()
    expect(screen.getByText('docker-ai-worker')).toBeInTheDocument()
    expect(screen.queryByText('internal-worker-id')).not.toBeInTheDocument()
    expect(screen.queryByText('internal-task-id')).not.toBeInTheDocument()
    expect(screen.queryByText('internal-conversation-id')).not.toBeInTheDocument()
    expect(conversationApi.getById).toHaveBeenCalledWith(conversationSummary.id)
  })

  it('starts with no conversation selected and shows the empty thread state', async () => {
    render(<App />)

    expect(await screen.findByText('Start a new conversation by sending a prompt below.')).toBeInTheDocument()
    expect(conversationApi.getById).not.toHaveBeenCalled()
  })

  it('starts a new conversation and selects the conversation returned by the backend', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Start a new conversation by sending a prompt below.')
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

  it('continues the active conversation when submitting a prompt', async () => {
    localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Spring Boot makes Java services easier to configure and run.')
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Continue this')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalledWith(
        expect.objectContaining({
          conversationMode: 'SAME_CHAT',
          conversationId: conversationSummary.id,
        }),
      )
    })
  })

  it('selects a different task type and model before submitting', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Start a new conversation by sending a prompt below.')
    await user.selectOptions(screen.getByDisplayValue('Chat'), 'CODE')
    await user.clear(screen.getByPlaceholderText('Requested model'))
    await user.type(screen.getByPlaceholderText('Requested model'), 'codellama')
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Write a helper')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalledWith(
        expect.objectContaining({
          prompt: 'Write a helper',
          taskType: 'CODE',
          requestedModel: 'codellama',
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

    await screen.findByText('Start a new conversation by sending a prompt below.')
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'No conversation id')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalled()
    })
    expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
  })

  it('validates blank prompts and reports task creation failure', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Start a new conversation by sending a prompt below.')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))
    expect(screen.getByText('Enter a prompt before creating a task.')).toBeInTheDocument()
    expect(taskApi.create).not.toHaveBeenCalled()

    taskApi.create.mockRejectedValueOnce(new Error('bad task'))
    await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Will fail')
    await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

    expect(await screen.findByText('Task creation failed.')).toBeInTheDocument()
  })

  it('resets the active conversation when its detail can no longer be loaded', async () => {
    localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
    conversationApi.getById.mockRejectedValueOnce(new Error('gone'))
    render(<App />)

    await waitFor(() => {
      expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
    })
    expect(await screen.findByText('Start a new conversation by sending a prompt below.')).toBeInTheDocument()
  })

  it('falls back to an empty thread when the conversation has no tasks yet', async () => {
    localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
    conversationApi.getById.mockResolvedValueOnce({ id: conversationSummary.id, title: 'Untitled' })
    render(<App />)

    expect(await screen.findByText('Start a new conversation by sending a prompt below.')).toBeInTheDocument()
  })

  it('shows dashboard refresh errors cleanly', async () => {
    workerNodeApi.getAll.mockRejectedValueOnce(new Error('offline'))

    render(<App />)

    expect(await screen.findByText('Unable to refresh dashboard. Check that the backend is running.')).toBeInTheDocument()
  })

  it('switches to the worker fleet tab and back', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Start a new conversation by sending a prompt below.')
    await user.click(selectTab('Worker Fleet'))

    expect(await screen.findByRole('heading', { name: 'Register Worker' })).toBeInTheDocument()
    expect(screen.getByText('docker-ai-worker')).toBeInTheDocument()

    await user.click(selectTab('Chat'))
    expect(await screen.findByText('Start a new conversation by sending a prompt below.')).toBeInTheDocument()
  })

  it('registers workers with parsed numbers and model list', async () => {
    const user = userEvent.setup()
    render(<App />)

    await user.click(selectTab('Worker Fleet'))
    await screen.findByRole('heading', { name: 'Register Worker' })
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
    expect(await screen.findByText('Worker registered.')).toBeInTheDocument()
  })

  it('handles heartbeat, remove, refresh, and registration failures', async () => {
    const user = userEvent.setup()
    render(<App />)

    await user.click(selectTab('Worker Fleet'))
    await screen.findByText('docker-ai-worker')

    await user.click(screen.getByRole('button', { name: 'Heartbeat' }))
    expect(await screen.findByText('Heartbeat sent.')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Refresh' }))
    expect(await screen.findByText('docker-ai-worker')).toBeInTheDocument()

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

  it('renders empty worker fleet state', async () => {
    workerNodeApi.getAll.mockResolvedValue([])
    const user = userEvent.setup()
    render(<App />)

    await user.click(selectTab('Worker Fleet'))
    expect(await screen.findByText('No workers registered yet.')).toBeInTheDocument()
  })

  it('renders worker cards with missing gpu and model list fallbacks', async () => {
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
    const user = userEvent.setup()
    render(<App />)

    await user.click(selectTab('Worker Fleet'))
    expect(await screen.findByText('minimal-worker')).toBeInTheDocument()
    expect(screen.getByText('No model list')).toBeInTheDocument()
    expect(screen.getByText('None')).toBeInTheDocument()
    expect(screen.getAllByText('Not available').length).toBeGreaterThan(0)
  })

  it('renders waiting, failed, unassigned, and unresolved-worker chat turns', async () => {
    localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
    conversationApi.getById.mockResolvedValueOnce({
      id: conversationSummary.id,
      title: 'Mixed states',
      tasks: [
        {
          id: 'task-waiting',
          prompt: 'Still running',
          status: 'RUNNING',
          createdAt: 'not-a-date',
        },
        {
          id: 'task-failed',
          prompt: 'Broken task',
          status: 'FAILED',
          errorMessage: 'Model failed',
          assignedWorkerId: 'missing-worker',
        },
        {
          id: 'task-legacy-node',
          prompt: 'Uses legacy node id',
          status: 'COMPLETED',
          result: 'done via legacy field',
          assignedNodeId: worker.id,
        },
      ],
    })
    render(<App />)

    expect(await screen.findByText('Waiting for worker output...')).toBeInTheDocument()
    expect(screen.getByText('Model failed')).toBeInTheDocument()
    expect(screen.getByText('Assigned worker unavailable')).toBeInTheDocument()
    expect(screen.getByText('Unassigned')).toBeInTheDocument()
    expect(screen.getByText('done via legacy field')).toBeInTheDocument()
    expect(screen.getAllByText('docker-ai-worker').length).toBeGreaterThan(0)
  })

  it('shows an empty conversation list state in the sidebar', async () => {
    conversationApi.getAll.mockResolvedValue([])
    render(<App />)

    expect(await screen.findByText('No conversations yet.')).toBeInTheDocument()
  })

  it('renders a plural message count and an untitled fallback for conversations', async () => {
    conversationApi.getAll.mockResolvedValue([
      { id: 'conversation-a', title: '', messageCount: 2, lastActivityAt: '2026-06-26T12:00:00' },
    ])
    const user = userEvent.setup()
    render(<App />)

    expect(await screen.findByText('Untitled conversation')).toBeInTheDocument()
    expect(screen.getByText((text) => text.includes('2 messages'))).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Rename' }))
    expect(screen.getByLabelText('Conversation title')).toHaveValue('')
  })

  it('selects a conversation from the sidebar and starts a new one', async () => {
    conversationApi.getAll.mockResolvedValue([
      conversationSummary,
      { id: 'conversation-2', title: 'Second chat', messageCount: 1, lastActivityAt: '2026-06-26T12:05:00' },
    ])
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Second chat')
    await user.click(screen.getByText('Second chat'))

    await waitFor(() => {
      expect(conversationApi.getById).toHaveBeenCalledWith('conversation-2')
    })
    expect(localStorage.getItem('devforge.currentConversationId')).toBe('conversation-2')

    await user.click(screen.getByRole('button', { name: '+ New' }))
    expect(await screen.findByText('Start a new conversation by sending a prompt below.')).toBeInTheDocument()
    expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
  })

  it('renames a conversation, including a blank title that leaves it unchanged', async () => {
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Explain Spring Boot')
    await user.click(await screen.findByRole('button', { name: 'Rename' }))
    const titleInput = screen.getByLabelText('Conversation title')
    await user.clear(titleInput)
    await user.type(titleInput, '   ')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(conversationApi.rename).not.toHaveBeenCalled()
    expect(screen.queryByLabelText('Conversation title')).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Rename' }))
    await user.clear(screen.getByLabelText('Conversation title'))
    await user.type(screen.getByLabelText('Conversation title'), 'New title')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => {
      expect(conversationApi.rename).toHaveBeenCalledWith(conversationSummary.id, 'New title')
    })
    expect(await screen.findByText('Conversation renamed.')).toBeInTheDocument()
  })

  it('cancels an in-progress rename without saving', async () => {
    const user = userEvent.setup()
    render(<App />)

    await user.click(await screen.findByRole('button', { name: 'Rename' }))
    await user.type(screen.getByLabelText('Conversation title'), ' more text')
    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(conversationApi.rename).not.toHaveBeenCalled()
    expect(screen.queryByLabelText('Conversation title')).not.toBeInTheDocument()
  })

  it('reports a conversation rename failure', async () => {
    conversationApi.rename.mockRejectedValueOnce(new Error('rename failed'))
    const user = userEvent.setup()
    render(<App />)

    await user.click(await screen.findByRole('button', { name: 'Rename' }))
    await user.clear(screen.getByLabelText('Conversation title'))
    await user.type(screen.getByLabelText('Conversation title'), 'New title')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByText('Failed to rename conversation.')).toBeInTheDocument()
  })

  it('deletes the active conversation and returns to the new-conversation state', async () => {
    localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Spring Boot makes Java services easier to configure and run.')
    await user.click(screen.getByRole('button', { name: 'Delete' }))

    await waitFor(() => {
      expect(conversationApi.delete).toHaveBeenCalledWith(conversationSummary.id)
    })
    expect(await screen.findByText('Conversation deleted.')).toBeInTheDocument()
    expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
  })

  it('does not delete a conversation when the confirmation is dismissed', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(false)
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Explain Spring Boot')
    await user.click(screen.getByRole('button', { name: 'Delete' }))

    expect(conversationApi.delete).not.toHaveBeenCalled()
  })

  it('reports a conversation delete failure', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    conversationApi.delete.mockRejectedValueOnce(new Error('delete failed'))
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Explain Spring Boot')
    await user.click(screen.getByRole('button', { name: 'Delete' }))

    expect(await screen.findByText('Failed to delete conversation.')).toBeInTheDocument()
  })

  it('deletes a conversation that is not currently active without resetting selection', async () => {
    conversationApi.getAll.mockResolvedValue([
      conversationSummary,
      { id: 'conversation-2', title: 'Second chat', messageCount: 1, lastActivityAt: '2026-06-26T12:05:00' },
    ])
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    const user = userEvent.setup()
    render(<App />)

    await screen.findByText('Second chat')
    await user.click(within(screen.getByRole('complementary')).getByText('Explain Spring Boot'))
    await screen.findByText('Spring Boot makes Java services easier to configure and run.')

    const secondItem = screen.getByText('Second chat').closest('li')
    await user.click(within(secondItem).getByRole('button', { name: 'Delete' }))

    await waitFor(() => {
      expect(conversationApi.delete).toHaveBeenCalledWith('conversation-2')
    })
    expect(screen.getByText('Spring Boot makes Java services easier to configure and run.')).toBeInTheDocument()
  })
})
