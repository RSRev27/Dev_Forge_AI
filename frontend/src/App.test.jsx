import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import App from './App'
import { ApiError, authApi, conversationApi, taskApi, userApi, workerNodeApi } from './api/api'

vi.mock('./api/api', async () => {
  const actual = await vi.importActual('./api/api')

  return {
    ApiError: actual.ApiError,
    taskApi: { getAll: vi.fn(), create: vi.fn() },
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
    userApi: {
      getAll: vi.fn(),
      create: vi.fn(),
      updateRole: vi.fn(),
      delete: vi.fn(),
    },
    authApi: { login: vi.fn(), me: vi.fn() },
  }
})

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

const adminUser = { username: 'admin', role: 'ADMIN', createdAt: '2026-06-01T09:00:00' }
const viewerUser = { username: 'vera', role: 'VIEWER', createdAt: '2026-06-02T09:00:00' }

function signInAs(role, username = 'admin') {
  localStorage.setItem('devforge.authToken', 'token-abc')
  localStorage.setItem('devforge.authUser', JSON.stringify({ username, role }))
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
    userApi.getAll.mockResolvedValue([adminUser, viewerUser])
    userApi.create.mockResolvedValue(viewerUser)
    userApi.updateRole.mockResolvedValue({ ...viewerUser, role: 'OPERATOR' })
    userApi.delete.mockResolvedValue(null)
    workerNodeApi.register.mockResolvedValue(worker)
    workerNodeApi.heartbeat.mockResolvedValue(worker)
    workerNodeApi.delete.mockResolvedValue(null)
    conversationApi.rename.mockResolvedValue({ ...conversationSummary, title: 'Renamed' })
    conversationApi.delete.mockResolvedValue(null)
    authApi.login.mockResolvedValue({ token: 'token-abc', username: 'admin', role: 'ADMIN' })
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
    localStorage.clear()
  })

  describe('authentication', () => {
    it('shows the login page when signed out and does not call the API', async () => {
      render(<App />)

      expect(await screen.findByRole('button', { name: 'Sign In' })).toBeInTheDocument()
      expect(taskApi.getAll).not.toHaveBeenCalled()
      expect(conversationApi.getAll).not.toHaveBeenCalled()
    })

    it('signs in and stores the session', async () => {
      const user = userEvent.setup()
      render(<App />)

      await user.type(await screen.findByLabelText('Username'), 'admin')
      await user.type(screen.getByLabelText('Password'), 'secret-password')
      await user.click(screen.getByRole('button', { name: 'Sign In' }))

      await waitFor(() => {
        expect(authApi.login).toHaveBeenCalledWith('admin', 'secret-password')
      })
      expect(localStorage.getItem('devforge.authToken')).toBe('token-abc')
      expect(await screen.findByRole('button', { name: 'Sign Out' })).toBeInTheDocument()
    })

    it('reports a failed sign-in without revealing which field was wrong', async () => {
      authApi.login.mockRejectedValueOnce(new ApiError('Invalid username or password', 401))
      const user = userEvent.setup()
      render(<App />)

      await user.type(await screen.findByLabelText('Username'), 'admin')
      await user.type(screen.getByLabelText('Password'), 'wrong')
      await user.click(screen.getByRole('button', { name: 'Sign In' }))

      expect(await screen.findByText('Invalid username or password.')).toBeInTheDocument()
      expect(localStorage.getItem('devforge.authToken')).toBeNull()
    })

    it('requires both fields before calling the API', async () => {
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Sign In' }))

      expect(screen.getByText('Enter both a username and a password.')).toBeInTheDocument()
      expect(authApi.login).not.toHaveBeenCalled()
    })

    it('signs out and clears the stored session', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Sign Out' }))

      expect(localStorage.getItem('devforge.authToken')).toBeNull()
      expect(await screen.findByRole('button', { name: 'Sign In' })).toBeInTheDocument()
    })

    it('forces a re-login when the backend rejects the token', async () => {
      signInAs('ADMIN')
      workerNodeApi.getAll.mockRejectedValueOnce(new ApiError('Authentication required', 401))
      render(<App />)

      expect(await screen.findByText('Your session expired. Please sign in again.')).toBeInTheDocument()
      expect(localStorage.getItem('devforge.authToken')).toBeNull()
      expect(screen.getByRole('button', { name: 'Sign In' })).toBeInTheDocument()
    })

    it('shows a generic error for non-auth failures without signing out', async () => {
      signInAs('ADMIN')
      workerNodeApi.getAll.mockRejectedValueOnce(new ApiError('boom', 500))
      render(<App />)

      expect(
        await screen.findByText('Unable to refresh dashboard. Check that the backend is running.'),
      ).toBeInTheDocument()
      expect(localStorage.getItem('devforge.authToken')).toBe('token-abc')
    })
  })

  describe('role gating', () => {
    it('hides the composer, conversation actions, and admin tabs from a viewer', async () => {
      signInAs('VIEWER', 'vera')
      localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
      render(<App />)

      expect(
        await screen.findByText(
          'Your role is read-only. Ask an administrator for OPERATOR access to send prompts.',
        ),
      ).toBeInTheDocument()
      expect(screen.queryByPlaceholderText('Enter a prompt for the local model')).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Rename' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: '+ New' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Users' })).not.toBeInTheDocument()
      expect(userApi.getAll).not.toHaveBeenCalled()
    })

    it('hides worker management controls from a non-admin', async () => {
      signInAs('OPERATOR', 'olive')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Worker Fleet' }))

      expect(await screen.findByText('docker-ai-worker')).toBeInTheDocument()
      expect(screen.queryByRole('heading', { name: 'Register Worker' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Heartbeat' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument()
    })

    it('lets an operator submit prompts', async () => {
      signInAs('OPERATOR', 'olive')
      const user = userEvent.setup()
      render(<App />)

      await user.type(
        await screen.findByPlaceholderText('Enter a prompt for the local model'),
        'Operator prompt',
      )
      await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

      await waitFor(() => {
        expect(taskApi.create).toHaveBeenCalledWith(
          expect.objectContaining({ prompt: 'Operator prompt' }),
        )
      })
    })

    it('shows the Users tab to an admin', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Users' }))

      expect(await screen.findByRole('heading', { name: 'Add User' })).toBeInTheDocument()
      expect(screen.getByText('vera')).toBeInTheDocument()
    })
  })

  describe('user management', () => {
    it('creates a user, changes a role, and deletes a user', async () => {
      signInAs('ADMIN')
      vi.spyOn(window, 'confirm').mockReturnValue(true)
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Users' }))
      await screen.findByRole('heading', { name: 'Add User' })

      await user.type(screen.getByPlaceholderText('Username'), 'newbie')
      await user.type(screen.getByPlaceholderText('Password (min 8 characters)'), 'password123')
      await user.selectOptions(screen.getByLabelText('New user role'), 'OPERATOR')
      await user.click(screen.getByRole('button', { name: 'Create User' }))

      await waitFor(() => {
        expect(userApi.create).toHaveBeenCalledWith({
          username: 'newbie',
          password: 'password123',
          role: 'OPERATOR',
        })
      })

      await user.selectOptions(screen.getByLabelText('Role for vera'), 'OPERATOR')
      await waitFor(() => {
        expect(userApi.updateRole).toHaveBeenCalledWith('vera', 'OPERATOR')
      })

      const veraCard = screen.getByText('vera').closest('article')
      await user.click(within(veraCard).getByRole('button', { name: 'Remove' }))
      await waitFor(() => {
        expect(userApi.delete).toHaveBeenCalledWith('vera')
      })
    })

    it('does not offer a remove button for the signed-in admin', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Users' }))

      const adminCard = (await screen.findByText('admin')).closest('article')
      expect(within(adminCard).getByText('This is you')).toBeInTheDocument()
      expect(within(adminCard).queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument()
    })

    it('does not delete a user when the confirmation is dismissed', async () => {
      signInAs('ADMIN')
      vi.spyOn(window, 'confirm').mockReturnValue(false)
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Users' }))
      const veraCard = (await screen.findByText('vera')).closest('article')
      await user.click(within(veraCard).getByRole('button', { name: 'Remove' }))

      expect(userApi.delete).not.toHaveBeenCalled()
    })

    it('reports user management failures', async () => {
      signInAs('ADMIN')
      vi.spyOn(window, 'confirm').mockReturnValue(true)
      userApi.create.mockRejectedValueOnce(new ApiError('bad', 400))
      userApi.updateRole.mockRejectedValueOnce(new ApiError('bad', 409))
      userApi.delete.mockRejectedValueOnce(new ApiError('bad', 409))
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Users' }))
      await screen.findByRole('heading', { name: 'Add User' })

      await user.type(screen.getByPlaceholderText('Username'), 'newbie')
      await user.type(screen.getByPlaceholderText('Password (min 8 characters)'), 'password123')
      await user.click(screen.getByRole('button', { name: 'Create User' }))
      expect(
        await screen.findByText('Failed to create user. Check the username and password length.'),
      ).toBeInTheDocument()

      await user.selectOptions(screen.getByLabelText('Role for vera'), 'ADMIN')
      expect(await screen.findByText('Failed to update user role.')).toBeInTheDocument()

      const veraCard = screen.getByText('vera').closest('article')
      await user.click(within(veraCard).getByRole('button', { name: 'Remove' }))
      expect(await screen.findByText('Failed to remove user.')).toBeInTheDocument()
    })

    it('renders an empty user list state', async () => {
      signInAs('ADMIN')
      userApi.getAll.mockResolvedValue([])
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Users' }))

      expect(await screen.findByText('No users found.')).toBeInTheDocument()
    })
  })

  describe('conversations', () => {
    it('restores the last-selected conversation and renders its thread', async () => {
      signInAs('ADMIN')
      localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
      render(<App />)

      expect(
        await screen.findByText('Spring Boot makes Java services easier to configure and run.'),
      ).toBeInTheDocument()
      expect(within(screen.getByRole('complementary')).getByText('Explain Spring Boot')).toBeInTheDocument()
      expect(screen.queryByText('internal-task-id')).not.toBeInTheDocument()
      expect(screen.queryByText('internal-conversation-id')).not.toBeInTheDocument()
    })

    it('starts with no conversation selected and shows the empty thread state', async () => {
      signInAs('ADMIN')
      render(<App />)

      expect(
        await screen.findByText('Start a new conversation by sending a prompt below.'),
      ).toBeInTheDocument()
      expect(conversationApi.getById).not.toHaveBeenCalled()
    })

    it('starts a new conversation and selects the one returned by the backend', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.type(
        await screen.findByPlaceholderText('Enter a prompt for the local model'),
        'What is DevForge AI?',
      )
      await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

      await waitFor(() => {
        expect(taskApi.create).toHaveBeenCalledWith(
          expect.objectContaining({
            prompt: 'What is DevForge AI?',
            conversationMode: 'NEW_CHAT',
            conversationId: '',
          }),
        )
      })
      expect(localStorage.getItem('devforge.currentConversationId')).toBe('new-conversation-id')
    })

    it('continues the active conversation when submitting a prompt', async () => {
      signInAs('ADMIN')
      localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
      const user = userEvent.setup()
      render(<App />)

      await user.type(
        await screen.findByPlaceholderText('Enter a prompt for the local model'),
        'Continue this',
      )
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
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.selectOptions(await screen.findByDisplayValue('Chat'), 'CODE')
      await user.clear(screen.getByPlaceholderText('Requested model'))
      await user.type(screen.getByPlaceholderText('Requested model'), 'codellama')
      await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Write a helper')
      await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

      await waitFor(() => {
        expect(taskApi.create).toHaveBeenCalledWith(
          expect.objectContaining({
            taskType: 'CODE',
            requestedModel: 'codellama',
          }),
        )
      })
    })

    it('keeps conversation storage unchanged when the backend omits a conversation id', async () => {
      signInAs('ADMIN')
      taskApi.create.mockResolvedValueOnce({ ...completedTask, conversationId: '', status: 'QUEUED' })
      const user = userEvent.setup()
      render(<App />)

      await user.type(
        await screen.findByPlaceholderText('Enter a prompt for the local model'),
        'No conversation id',
      )
      await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

      await waitFor(() => {
        expect(taskApi.create).toHaveBeenCalled()
      })
      expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
    })

    it('validates blank prompts and reports task creation failure', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Submit Prompt' }))
      expect(screen.getByText('Enter a prompt before creating a task.')).toBeInTheDocument()
      expect(taskApi.create).not.toHaveBeenCalled()

      taskApi.create.mockRejectedValueOnce(new ApiError('bad task', 400))
      await user.type(screen.getByPlaceholderText('Enter a prompt for the local model'), 'Will fail')
      await user.click(screen.getByRole('button', { name: 'Submit Prompt' }))

      expect(await screen.findByText('Task creation failed.')).toBeInTheDocument()
    })

    it('resets the active conversation when its detail can no longer be loaded', async () => {
      signInAs('ADMIN')
      localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
      conversationApi.getById.mockRejectedValueOnce(new ApiError('gone', 404))
      render(<App />)

      await waitFor(() => {
        expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
      })
      expect(
        await screen.findByText('Start a new conversation by sending a prompt below.'),
      ).toBeInTheDocument()
    })

    it('falls back to an empty thread when the conversation has no tasks yet', async () => {
      signInAs('ADMIN')
      localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
      conversationApi.getById.mockResolvedValueOnce({ id: conversationSummary.id, title: 'Untitled' })
      render(<App />)

      expect(
        await screen.findByText('Start a new conversation by sending a prompt below.'),
      ).toBeInTheDocument()
    })

    it('renders waiting, failed, unassigned, and unresolved-worker chat turns', async () => {
      signInAs('ADMIN')
      localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
      conversationApi.getById.mockResolvedValue({
        id: conversationSummary.id,
        title: 'Mixed states',
        tasks: [
          { id: 'task-waiting', prompt: 'Still running', status: 'RUNNING', createdAt: 'not-a-date' },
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
    })

    it('shows an empty conversation list state in the sidebar', async () => {
      signInAs('ADMIN')
      conversationApi.getAll.mockResolvedValue([])
      render(<App />)

      expect(await screen.findByText('No conversations yet.')).toBeInTheDocument()
    })

    it('renders a plural message count and an untitled fallback', async () => {
      signInAs('ADMIN')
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
      signInAs('ADMIN')
      conversationApi.getAll.mockResolvedValue([
        conversationSummary,
        { id: 'conversation-2', title: 'Second chat', messageCount: 1, lastActivityAt: '2026-06-26T12:05:00' },
      ])
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByText('Second chat'))

      await waitFor(() => {
        expect(conversationApi.getById).toHaveBeenCalledWith('conversation-2')
      })
      expect(localStorage.getItem('devforge.currentConversationId')).toBe('conversation-2')

      await user.click(screen.getByRole('button', { name: '+ New' }))
      expect(
        await screen.findByText('Start a new conversation by sending a prompt below.'),
      ).toBeInTheDocument()
      expect(localStorage.getItem('devforge.currentConversationId')).toBeNull()
    })

    it('renames a conversation, ignoring a blank title', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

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
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Rename' }))
      await user.type(screen.getByLabelText('Conversation title'), ' more text')
      await user.click(screen.getByRole('button', { name: 'Cancel' }))

      expect(conversationApi.rename).not.toHaveBeenCalled()
      expect(screen.queryByLabelText('Conversation title')).not.toBeInTheDocument()
    })

    it('reports a conversation rename failure', async () => {
      signInAs('ADMIN')
      conversationApi.rename.mockRejectedValueOnce(new ApiError('rename failed', 500))
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Rename' }))
      await user.clear(screen.getByLabelText('Conversation title'))
      await user.type(screen.getByLabelText('Conversation title'), 'New title')
      await user.click(screen.getByRole('button', { name: 'Save' }))

      expect(await screen.findByText('Failed to rename conversation.')).toBeInTheDocument()
    })

    it('deletes the active conversation and returns to the new-conversation state', async () => {
      signInAs('ADMIN')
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
      signInAs('ADMIN')
      vi.spyOn(window, 'confirm').mockReturnValue(false)
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Delete' }))

      expect(conversationApi.delete).not.toHaveBeenCalled()
    })

    it('reports a conversation delete failure', async () => {
      signInAs('ADMIN')
      vi.spyOn(window, 'confirm').mockReturnValue(true)
      conversationApi.delete.mockRejectedValueOnce(new ApiError('delete failed', 500))
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Delete' }))

      expect(await screen.findByText('Failed to delete conversation.')).toBeInTheDocument()
    })

    it('deletes a non-active conversation without resetting the selection', async () => {
      signInAs('ADMIN')
      localStorage.setItem('devforge.currentConversationId', conversationSummary.id)
      conversationApi.getAll.mockResolvedValue([
        conversationSummary,
        { id: 'conversation-2', title: 'Second chat', messageCount: 1, lastActivityAt: '2026-06-26T12:05:00' },
      ])
      vi.spyOn(window, 'confirm').mockReturnValue(true)
      const user = userEvent.setup()
      render(<App />)

      await screen.findByText('Spring Boot makes Java services easier to configure and run.')
      const secondItem = screen.getByText('Second chat').closest('li')
      await user.click(within(secondItem).getByRole('button', { name: 'Delete' }))

      await waitFor(() => {
        expect(conversationApi.delete).toHaveBeenCalledWith('conversation-2')
      })
      expect(
        screen.getByText('Spring Boot makes Java services easier to configure and run.'),
      ).toBeInTheDocument()
    })
  })

  describe('worker fleet', () => {
    it('switches to the worker fleet tab and back', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Worker Fleet' }))
      expect(await screen.findByRole('heading', { name: 'Register Worker' })).toBeInTheDocument()

      await user.click(selectTab('Chat'))
      expect(
        await screen.findByText('Start a new conversation by sending a prompt below.'),
      ).toBeInTheDocument()
    })

    it('registers workers with parsed numbers and model list', async () => {
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Worker Fleet' }))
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
      await user.type(
        screen.getByPlaceholderText('Supported models, comma-separated'),
        'llama3.2, tinyllama',
      )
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
      signInAs('ADMIN')
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Worker Fleet' }))
      await screen.findByText('docker-ai-worker')

      await user.click(screen.getByRole('button', { name: 'Heartbeat' }))
      expect(await screen.findByText('Heartbeat sent.')).toBeInTheDocument()

      await user.click(screen.getByRole('button', { name: 'Refresh' }))
      expect(await screen.findByText('docker-ai-worker')).toBeInTheDocument()

      await user.click(screen.getByRole('button', { name: 'Remove' }))
      expect(await screen.findByText('Worker removed.')).toBeInTheDocument()

      workerNodeApi.heartbeat.mockRejectedValueOnce(new ApiError('heartbeat failed', 500))
      await user.click(screen.getByRole('button', { name: 'Heartbeat' }))
      expect(await screen.findByText('Heartbeat failed.')).toBeInTheDocument()

      workerNodeApi.delete.mockRejectedValueOnce(new ApiError('delete failed', 500))
      await user.click(screen.getByRole('button', { name: 'Remove' }))
      expect(await screen.findByText('Failed to remove worker.')).toBeInTheDocument()

      workerNodeApi.register.mockRejectedValueOnce(new ApiError('register failed', 400))
      await user.click(screen.getByRole('button', { name: 'Register Worker' }))
      expect(
        await screen.findByText('Worker registration failed. Check the form values.'),
      ).toBeInTheDocument()
    })

    it('renders empty worker fleet state', async () => {
      signInAs('ADMIN')
      workerNodeApi.getAll.mockResolvedValue([])
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Worker Fleet' }))

      expect(await screen.findByText('No workers registered yet.')).toBeInTheDocument()
    })

    it('renders worker cards with missing gpu and model list fallbacks', async () => {
      signInAs('ADMIN')
      workerNodeApi.getAll.mockResolvedValue([
        { ...worker, name: 'minimal-worker', gpu: '', supportedModels: [], lastHeartbeat: null },
      ])
      const user = userEvent.setup()
      render(<App />)

      await user.click(await screen.findByRole('button', { name: 'Worker Fleet' }))

      expect(await screen.findByText('minimal-worker')).toBeInTheDocument()
      expect(screen.getByText('No model list')).toBeInTheDocument()
      expect(screen.getByText('None')).toBeInTheDocument()
      expect(screen.getAllByText('Not available').length).toBeGreaterThan(0)
    })
  })
})
