import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  Alert,
  App,
  Button,
  DatePicker,
  Form,
  Grid,
  Input,
  Modal,
  Space,
  Table,
  Typography,
} from 'antd'
import type { TableColumnsType, TablePaginationConfig } from 'antd'
import { DeleteOutlined, PlusOutlined, QrcodeOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import dayjs, { type Dayjs } from 'dayjs'
import { QRCodeSVG } from 'qrcode.react'
import { createUrl, deleteUrl, listUrls, updateUrlStatus } from '../api/urlApi'
import { getErrorMessage } from '../api/http'
import type { UrlItem } from '../types/api'

function linkStatus(link: UrlItem) {
  if (link.expirationDate && dayjs(link.expirationDate).isBefore(dayjs())) return 'Expired'
  return link.isActive ? 'Enabled' : 'Inactive'
}

function LinkStatus({ link }: { link: UrlItem }) {
  const status = linkStatus(link)
  return (
    <span className={`link-status editorial-label${status === 'Enabled' ? ' link-status-active' : ''}`}>
      {status}
    </span>
  )
}

export function UrlsPage() {
  const queryClient = useQueryClient()
  const { message, modal } = App.useApp()
  const compact = !Grid.useBreakpoint().md
  const [page, setPage] = useState(0)
  const [pageSize, setPageSize] = useState(10)
  const [createOpen, setCreateOpen] = useState(false)
  const [qrUrl, setQrUrl] = useState<UrlItem | null>(null)
  const [newLinkId, setNewLinkId] = useState<number>()
  const [form] = Form.useForm<{ originalUrl: string; expirationDate?: Dayjs }>()

  const query = useQuery({
    queryKey: ['urls', page, pageSize],
    queryFn: () => listUrls(page, pageSize, 'createdAt,desc'),
  })

  const createMutation = useMutation({
    mutationFn: createUrl,
    onSuccess: async (link) => {
      setNewLinkId(link.id)
      setPage(0)
      message.success('Short URL created')
      setCreateOpen(false)
      form.resetFields()
      await queryClient.invalidateQueries({ queryKey: ['urls'] })
    },
  })

  const deleteMutation = useMutation({
    mutationFn: deleteUrl,
    onSuccess: async () => {
      message.success('Short URL deleted')
      await queryClient.invalidateQueries({ queryKey: ['urls'] })
    },
    onError: (error) => { message.error(getErrorMessage(error, 'Failed to delete short link')) },
  })

  const statusMutation = useMutation({
    mutationFn: ({ id, active }: { id: number; active: boolean }) => updateUrlStatus(id, active),
    onSuccess: async (_, { id, active }) => {
      message.success(active ? 'Short link reactivated' : 'Short link deactivated')
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['urls'] }),
        queryClient.invalidateQueries({ queryKey: ['url', id] }),
      ])
    },
    onError: (error) => { message.error(getErrorMessage(error, 'Failed to update link status')) },
  })

  const columns = useMemo<TableColumnsType<UrlItem>>(
    () => [
      {
        title: 'Short link / Destination',
        key: 'link',
        render: (_, record) => (
          <div className="link-route">
            <Typography.Text
              className="link-route-short"
              copyable={{ text: record.shortUrl, tooltips: ['Copy short link', 'Copied'] }}
            >
              <a href={record.shortUrl} target="_blank" rel="noreferrer">{record.shortUrl}</a>
            </Typography.Text>
            <Typography.Text className="link-route-target" ellipsis={{ tooltip: record.originalUrl }}>
              {record.originalUrl}
            </Typography.Text>
            {compact && (
              <div className="link-route-meta">
                <LinkStatus link={record} />
                <span>{(record.clickCount ?? 0).toLocaleString()} clicks</span>
                <time dateTime={record.createdAt}>{dayjs(record.createdAt).format('YYYY-MM-DD HH:mm')}</time>
              </div>
            )}
          </div>
        ),
      },
      {
        title: 'Created',
        dataIndex: 'createdAt',
        key: 'createdAt',
        responsive: ['md'],
        width: 144,
        render: (value: string) => <time dateTime={value}>{dayjs(value).format('YYYY-MM-DD HH:mm')}</time>,
      },
      {
        title: 'Clicks',
        dataIndex: 'clickCount',
        key: 'clickCount',
        responsive: ['md'],
        align: 'right',
        width: 80,
        render: (clicks: number | null) => <strong className="link-click-count">{(clicks ?? 0).toLocaleString()}</strong>,
      },
      {
        title: 'Status',
        dataIndex: 'isActive',
        key: 'isActive',
        responsive: ['md'],
        width: 116,
        render: (_, record) => <LinkStatus link={record} />,
      },
      {
        title: 'Actions',
        key: 'actions',
        width: compact ? 116 : 252,
        render: (_, record) => (
          <Space size={4} className="link-actions">
            <Link className="link-detail" to={`/urls/${record.id}`}>Details</Link>
            <Button
              size="small"
              icon={<QrcodeOutlined />}
              aria-label={`Preview QR for ${record.shortCode}`}
              title="Preview QR"
              onClick={() => setQrUrl(record)}
            />
            <Button
              size="small"
              danger
              icon={<DeleteOutlined />}
              aria-label={`Delete ${record.shortCode}`}
              title="Delete short link"
              loading={deleteMutation.isPending && deleteMutation.variables === record.id}
              onClick={() => {
                modal.confirm({
                  title: 'Delete this short link?',
                  content: 'The short link will stop redirecting.',
                  okText: 'Delete',
                  okButtonProps: { danger: true },
                  onOk: () => deleteMutation.mutateAsync(record.id),
                })
              }}
            />
            {linkStatus(record) !== 'Expired' && (
              <Button
                size="small"
                loading={statusMutation.isPending && statusMutation.variables?.id === record.id}
                onClick={() => statusMutation.mutate({ id: record.id, active: !record.isActive })}
              >
                {record.isActive ? 'Deactivate' : 'Reactivate'}
              </Button>
            )}
          </Space>
        ),
      },
    ],
    [compact, deleteMutation, modal, statusMutation],
  )

  const pagination: TablePaginationConfig = {
    current: page + 1,
    pageSize,
    total: query.data?.totalElements ?? 0,
    showSizeChanger: true,
    showTotal: (total, [first, last]) => total === 0 ? '0 links' : `${first}–${last} of ${total} links`,
    onChange: (nextPage, nextSize) => {
      setPage(nextPage - 1)
      setPageSize(nextSize)
    },
  }

  return (
    <section className="links-page" aria-labelledby="links-title">
      <header className="links-heading">
        <div>
          <p className="editorial-label links-kicker">01 / Short links</p>
          <h1 id="links-title">Links Management</h1>
          <p className="links-intro">Create, share, and track the short links in your workspace.</p>
        </div>
        {query.data && (
          <div className="links-metric">
            <span className="editorial-label">Links in workspace</span>
            <strong>{query.data.totalElements.toLocaleString()}</strong>
          </div>
        )}
      </header>

      {query.isError && (
        <Alert type="error" showIcon message={getErrorMessage(query.error, 'Failed to load URLs')} />
      )}

      <div className="links-panel">
        <div className="links-toolbar">
          <h2 className="editorial-label">Link directory</h2>
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setCreateOpen(true)}>
            Create short link
          </Button>
        </div>
        <Table<UrlItem>
          rowKey="id"
          rowClassName={(link) => link.id === newLinkId ? 'link-row-created' : ''}
          className="links-table"
          tableLayout="fixed"
          scroll={compact ? undefined : { x: 820 }}
          loading={query.isLoading}
          columns={columns}
          dataSource={query.data?.content ?? []}
          pagination={pagination}
          locale={{ emptyText: query.isLoading || query.isError ? null : 'No short links yet. Create one to get started.' }}
        />
      </div>

      <Modal
        title="Create short link"
        open={createOpen}
        onCancel={() => setCreateOpen(false)}
        footer={null}
        destroyOnHidden
      >
        {createMutation.isError && (
          <Alert
            type="error"
            showIcon
            className="form-feedback"
            message={getErrorMessage(createMutation.error)}
          />
        )}
        <Form
          form={form}
          layout="vertical"
          onFinish={(values) =>
            createMutation.mutate({
              originalUrl: values.originalUrl,
              expirationDate: values.expirationDate
                ? values.expirationDate.toISOString()
                : null,
            })
          }
        >
          <Form.Item
            label="Original URL"
            name="originalUrl"
            rules={[
              { required: true, message: 'URL is required' },
              {
                pattern: /^(https?:\/\/).+/i,
                message: 'URL must start with http:// or https://',
              },
            ]}
          >
            <Input placeholder="https://example.com/very/long/path" />
          </Form.Item>
          <Form.Item label="Expiration (optional)" name="expirationDate">
            <DatePicker
              showTime
              style={{ width: '100%' }}
              disabledDate={(current) => !!current && current.isBefore(dayjs().startOf('day'))}
            />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={createMutation.isPending}>
            Create
          </Button>
        </Form>
      </Modal>

      <Modal
        title="QR preview"
        open={Boolean(qrUrl)}
        onCancel={() => setQrUrl(null)}
        footer={null}
      >
        {qrUrl && (
          <div className="links-qr-preview">
            <div className="qr-specimen-frame">
              <QRCodeSVG value={qrUrl.shortUrl} size={200} marginSize={4} title={`QR for ${qrUrl.shortCode}`} />
            </div>
            <Typography.Paragraph copyable className="links-qr-url">{qrUrl.shortUrl}</Typography.Paragraph>
          </div>
        )}
      </Modal>
    </section>
  )
}
