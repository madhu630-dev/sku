import { ChangeEvent, FormEvent, useEffect, useMemo, useState } from 'react';
import axios from 'axios';
import {
  AlertTriangle,
  ArrowDown,
  ArrowUp,
  CheckCircle2,
  Download,
  Folder,
  FolderEdit,
  FolderOpen,
  History,
  Image as ImageIcon,
  Layers,
  Lock,
  LogOut,
  Moon,
  Play,
  RotateCcw,
  Save,
  Search,
  Sparkles,
  Sun,
  Type,
  Upload,
  User as UserIcon,
  X,
} from 'lucide-react';

type StudioTab =
  | 'QUICK_ASSIGN'
  | 'BULK_RENAME'
  | 'FOLDER_RENAME'
  | 'SIMPLE_RENAME'
  | 'EXPLORER'
  | 'HISTORY';

interface DetectionReport {
  catalogRoot: string;
  mainCategories: string[];
  productFolders: string[];
  detectedConventions: string[];
  suggestedNextProductId: string;
  duplicateIdentifiers: string[];
}

interface NamingTemplate {
  id: number;
  templateName: string;
  mainCategory: string;
  patternType: string;
  defaultColourCode?: string;
  includeOg: boolean;
  startView: number;
}

interface RenameBatch {
  id: number;
  operationType: string;
  sourceFolder: string;
  targetFolder: string;
  totalItems: number;
  status: string;
  performedByUser?: string;
  createdAt?: string;
}

interface RenameHistoryItem {
  id: number;
  oldFullPath?: string;
  newFullPath?: string;
  oldFolder: string;
  newFolder: string;
  oldFilename: string;
  newFilename: string;
  oldSku?: string;
  newSku?: string;
  validationStatus: string;
  stepStatus?: string;
  undone: boolean;
}

interface StudioBatchDto {
  batch: RenameBatch;
  items: RenameHistoryItem[];
}

interface ExplorerFile {
  name: string;
  relativePath: string;
  sizeBytes: number;
  isImage: boolean;
  detectedBaseSku?: string;
}

interface ExplorerListing {
  catalogRoot: string;
  currentPath: string;
  subfolders: string[];
  files: ExplorerFile[];
}

interface SelectedImage {
  id: string;
  file: File;
  previewUrl: string;
  customName?: string;
}

const api = axios.create({ baseURL: '/api/sku-studio' });

api.interceptors.request.use((cfg) => {
  const tok = localStorage.getItem('asa_token');
  if (tok) cfg.headers.Authorization = `Bearer ${tok}`;
  return cfg;
});

export default function App() {
  const [authToken, setAuthToken] = useState<string | null>(() => localStorage.getItem('asa_token'));
  const [authUser, setAuthUser] = useState<string>('admin');
  const [loginUser, setLoginUser] = useState('');
  const [loginPass, setLoginPass] = useState('');
  const [loginErr, setLoginErr] = useState('');
  const [dark, setDark] = useState(() => localStorage.getItem('asa_theme') !== 'light');
  const [tab, setTab] = useState<StudioTab>('QUICK_ASSIGN');
  const [operatorName, setOperatorName] = useState('Store Staff');

  const [detection, setDetection] = useState<DetectionReport | null>(null);
  const [templates, setTemplates] = useState<NamingTemplate[]>([]);
  const [selectedImages, setSelectedImages] = useState<SelectedImage[]>([]);
  const [dragIdx, setDragIdx] = useState<number | null>(null);
  const [draggingOver, setDraggingOver] = useState(false);

  const [rootInput, setRootInput] = useState('');
  const [inPlaceFolder, setInPlaceFolder] = useState('');
  const [preview, setPreview] = useState<StudioBatchDto | null>(null);
  const [history, setHistory] = useState<StudioBatchDto[]>([]);
  const [interrupted, setInterrupted] = useState<StudioBatchDto[]>([]);
  const [feedback, setFeedback] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [busy, setBusy] = useState(false);

  const [qaForm, setQaForm] = useState({
    mainCategory: 'MS',
    folderNumber: 'MS1',
    productId: 'MS101',
    colourCode: 'BRWN',
    startView: '1',
    includeOg: true,
    templateName: '',
  });

  const [bulkForm, setBulkForm] = useState({
    mainCategory: 'MS',
    folderNumber: 'MS1',
    customPrefix: 'MS1',
    colourCode: '',
    startView: '1',
    includeOg: true,
  });

  const [folderForm, setFolderForm] = useState({ oldFolder: '', newFolderName: '' });
  const [simpleForm, setSimpleForm] = useState({
    sourceFolder: '',
    prefix: '',
    suffix: '',
    findText: '',
    replaceText: '',
    addSequence: false,
  });

  const [explorer, setExplorer] = useState<ExplorerListing | null>(null);
  const [explorerPath, setExplorerPath] = useState('');
  const [explorerSearch, setExplorerSearch] = useState('');
  const [selectedExplorerFiles, setSelectedExplorerFiles] = useState<string[]>([]);
  const [convertFmt, setConvertFmt] = useState('jpg');
  const [convertQuality, setConvertQuality] = useState('0.85');
  const [stampPosition, setStampPosition] = useState('BOTTOM_RIGHT');
  const [stampBaseOnly, setStampBaseOnly] = useState(false);
  const [printSkuAfterApply, setPrintSkuAfterApply] = useState(false);

  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark);
    localStorage.setItem('asa_theme', dark ? 'dark' : 'light');
  }, [dark]);

  const loadAll = async (cat?: string) => {
    try {
      const [dRes, tRes, hRes, iRes] = await Promise.all([
        api.get('/folders/detect', { params: cat ? { category: cat } : {} }),
        api.get('/templates'),
        api.get('/history'),
        api.get('/recovery/interrupted'),
      ]);
      const det: DetectionReport = dRes.data.data;
      setDetection(det);
      setRootInput(det.catalogRoot);
      setTemplates(tRes.data.data);
      setHistory(hRes.data.data);
      setInterrupted(iRes.data.data);

      if (det.productFolders.length > 0) {
        if (!folderForm.oldFolder) setFolderForm((p) => ({ ...p, oldFolder: det.productFolders[0] }));
        if (!inPlaceFolder) setInPlaceFolder(det.productFolders[0]);
        if (!simpleForm.sourceFolder) setSimpleForm((p) => ({ ...p, sourceFolder: det.productFolders[0] }));
      }
      setErrorMsg('');
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message
        || (err as { message?: string })?.message;
      setErrorMsg(`Backend connection/API error (port 8085): ${msg || 'Restart start_all.bat'}`);
    }
  };

  const loadExplorer = async (path = explorerPath, q = explorerSearch) => {
    try {
      const res = await api.get('/explorer', { params: { path, q } });
      setExplorer(res.data.data);
      setExplorerPath(res.data.data.currentPath);
    } catch {
      if (path) {
        try {
          const rootRes = await api.get('/explorer', { params: { path: '', q } });
          setExplorer(rootRes.data.data);
          setExplorerPath('');
          return;
        } catch {
          // fall through
        }
      }
      setErrorMsg('Failed to browse folder. Ensure the backend (port 8085) is running.');
    }
  };

  useEffect(() => {
    if (!authToken) return;
    axios
      .get('/api/auth/me', { headers: { Authorization: `Bearer ${authToken}` } })
      .then((res) => {
        setAuthUser(res.data.data.username);
        setOperatorName(res.data.data.username);
        loadAll();
        loadExplorer('');
      })
      .catch(() => {
        localStorage.removeItem('asa_token');
        setAuthToken(null);
      });
  }, [authToken]);

  const handleLogin = async (e: FormEvent) => {
    e.preventDefault();
    setLoginErr('');
    try {
      const res = await axios.post('/api/auth/login', { username: loginUser, password: loginPass });
      const { token, username } = res.data.data;
      localStorage.setItem('asa_token', token);
      setAuthUser(username);
      setOperatorName(username);
      setAuthToken(token);
    } catch {
      setLoginErr('Invalid username or password.');
    }
  };

  const handleLogout = () => {
    localStorage.removeItem('asa_token');
    setAuthToken(null);
  };

  const handleDownloadZip = async (batchId: number) => {
    const res = await api.get(`/batches/${batchId}/download`, { responseType: 'blob' });
    const url = URL.createObjectURL(new Blob([res.data]));
    const a = document.createElement('a');
    a.href = url;
    a.download = `sku_batch_${batchId}.zip`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const addFiles = (incoming: FileList | File[]) => {
    const valid = Array.from(incoming).filter((f) => /\.(png|jpe?g|webp)$/i.test(f.name));
    if (valid.length === 0) {
      setErrorMsg('Please drop or select PNG, JPG, JPEG, or WEBP images.');
      return;
    }
    setSelectedImages((prev) => [
      ...prev,
      ...valid.map((file, idx) => ({
        id: `${Date.now()}-${idx}-${file.name}`,
        file,
        previewUrl: URL.createObjectURL(file),
      })),
    ]);
    setPreview(null);
    setFeedback('');
    setErrorMsg('');
  };

  const handleFileSelect = (e: ChangeEvent<HTMLInputElement>) => {
    if (e.target.files) {
      addFiles(e.target.files);
      e.target.value = '';
    }
  };

  const removeSelected = (id: string) => {
    setSelectedImages((prev) => {
      const target = prev.find((x) => x.id === id);
      if (target) URL.revokeObjectURL(target.previewUrl);
      return prev.filter((x) => x.id !== id);
    });
  };

  const moveSelected = (from: number, to: number) => {
    if (to < 0 || to >= selectedImages.length || from === to) return;
    setSelectedImages((prev) => {
      const next = [...prev];
      const [moved] = next.splice(from, 1);
      next.splice(to, 0, moved);
      return next;
    });
  };

  const clearSelected = () => {
    selectedImages.forEach((s) => URL.revokeObjectURL(s.previewUrl));
    setSelectedImages([]);
  };

  // Preserve original extension by default; compute V1..Vn / OG strictly by manual order
  const liveProposedNames = useMemo(() => {
    const active = tab === 'BULK_RENAME' ? bulkForm : qaForm;
    const prefix = (tab === 'BULK_RENAME' ? bulkForm.customPrefix : qaForm.productId)
      .trim()
      .toUpperCase()
      .replace(/[^A-Z0-9]/g, '');
    const colour = active.colourCode.trim().toUpperCase().replace(/[^A-Z0-9]/g, '');
    const start = Math.max(1, Number(active.startView) || 1);

    return selectedImages.map((img, i) => {
      if (img.customName && img.customName.trim()) return img.customName.trim();
      const origExt = img.file.name.split('.').pop()?.toLowerCase() || 'png';
      const isOg = active.includeOg && i === selectedImages.length - 1;
      const viewTag = isOg ? 'OG' : `V${start + i}`;
      const base = colour ? `${prefix}_${viewTag}_${colour}` : `${prefix}_${viewTag}`;
      return `${base}.${origExt}`;
    });
  }, [selectedImages, qaForm, bulkForm, tab]);

  const handleSaveRoot = async (e: FormEvent) => {
    e.preventDefault();
    setErrorMsg('');
    setFeedback('');
    try {
      await api.put('/catalog-root', { catalogRoot: rootInput });
      await loadAll();
      await loadExplorer('');
      setFeedback(`Main catalog folder updated.`);
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Invalid folder path.');
    }
  };

  const handleSaveTemplate = async () => {
    if (!qaForm.templateName.trim()) {
      setErrorMsg('Enter a template name first.');
      return;
    }
    try {
      await api.post('/templates', {
        templateName: qaForm.templateName.trim(),
        mainCategory: qaForm.mainCategory,
        patternType: qaForm.colourCode.trim() ? 'MULTI_COLOUR' : 'SINGLE_COLOUR',
        defaultColourCode: qaForm.colourCode.trim() || null,
        includeOg: qaForm.includeOg,
        startView: Number(qaForm.startView) || 1,
      });
      setQaForm((p) => ({ ...p, templateName: '' }));
      await loadAll();
      setFeedback('Naming template saved.');
    } catch {
      setErrorMsg('Could not save template (name may already exist).');
    }
  };

  const applyTemplate = (tpl: NamingTemplate) => {
    setQaForm((p) => ({
      ...p,
      mainCategory: tpl.mainCategory,
      colourCode: tpl.defaultColourCode || '',
      includeOg: tpl.includeOg,
      startView: String(tpl.startView),
    }));
  };

  const submitUploadPreview = async (e: FormEvent) => {
    e.preventDefault();
    if (selectedImages.length === 0) {
      setErrorMsg('Please drag & drop or select images first.');
      return;
    }
    setBusy(true);
    setErrorMsg('');
    setFeedback('');
    try {
      const fd = new FormData();
      selectedImages.forEach((s) => fd.append('files', s.file));
      fd.append('performedBy', operatorName);
      if (tab === 'QUICK_ASSIGN') {
        fd.append('mainCategory', qaForm.mainCategory);
        fd.append('folderNumber', qaForm.folderNumber);
        fd.append('productId', qaForm.productId);
        if (qaForm.colourCode.trim()) fd.append('colourCode', qaForm.colourCode.trim());
        fd.append('startView', qaForm.startView);
        fd.append('includeOg', String(qaForm.includeOg));
        const res = await api.post('/preview/quick-assign', fd);
        let batchDto: StudioBatchDto = res.data.data;
        // Apply any per-image custom SKU overrides entered before preview
        for (let i = 0; i < selectedImages.length; i++) {
          const custom = selectedImages[i].customName?.trim();
          if (custom && batchDto.items[i] && custom !== batchDto.items[i].newFilename) {
            const ov = await api.put(`/preview/${batchDto.batch.id}/items/${batchDto.items[i].id}`, { newFilename: custom });
            batchDto = ov.data.data;
          }
        }
        setPreview(batchDto);
      } else {
        fd.append('mainCategory', bulkForm.mainCategory);
        fd.append('folderNumber', bulkForm.folderNumber);
        fd.append('customPrefix', bulkForm.customPrefix);
        if (bulkForm.colourCode.trim()) fd.append('colourCode', bulkForm.colourCode.trim());
        fd.append('startView', bulkForm.startView);
        fd.append('includeOg', String(bulkForm.includeOg));
        const res = await api.post('/preview/bulk-rename', fd);
        setPreview(res.data.data);
      }
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Preview failed.');
    } finally {
      setBusy(false);
    }
  };

  const submitInPlace = async () => {
    if (!inPlaceFolder) return;
    setBusy(true);
    setErrorMsg('');
    try {
      const res = await api.post('/preview/in-place-rename', {
        sourceFolder: inPlaceFolder,
        productId: bulkForm.customPrefix,
        colourCode: bulkForm.colourCode || null,
        startView: Number(bulkForm.startView),
        includeOg: bulkForm.includeOg,
        performedBy: operatorName,
      });
      setPreview(res.data.data);
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'In-place preview failed.');
    } finally {
      setBusy(false);
    }
  };

  const submitSimplePreview = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setErrorMsg('');
    try {
      const res = await api.post('/preview/simple-rename', { ...simpleForm, performedBy: operatorName });
      setPreview(res.data.data);
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Simple rename preview failed.');
    } finally {
      setBusy(false);
    }
  };

  const submitFolderPreview = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setErrorMsg('');
    try {
      const res = await api.post('/preview/folder-rename', { ...folderForm, performedBy: operatorName });
      setPreview(res.data.data);
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Folder preview failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleOverride = async (itemId: number, newFilename: string) => {
    if (!preview) return;
    try {
      const res = await api.put(`/preview/${preview.batch.id}/items/${itemId}`, { newFilename });
      setPreview(res.data.data);
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Could not update filename.');
    }
  };

  const handleExecute = async () => {
    if (!preview) return;
    if (!window.confirm(`Apply ${preview.items.length} operation(s) directly to ${preview.batch.targetFolder}? External backup & manifest will be created.`)) return;
    setBusy(true);
    setErrorMsg('');
    try {
      const res = await api.post(`/execute/${preview.batch.id}`);
      const executed: StudioBatchDto = res.data.data;
      setPreview(executed);
      if (printSkuAfterApply && executed.items.length > 0) {
        const relPaths = executed.items.map((it) =>
          it.newFolder ? `${it.newFolder}/${it.newFilename}` : it.newFilename
        );
        await api.post('/images/stamp-sku', {
          paths: relPaths,
          position: stampPosition,
          baseSkuOnly: stampBaseOnly,
        });
      }
      setFeedback(
        printSkuAfterApply
          ? `Batch #${executed.batch.id} executed & SKU printed onto ${executed.items.length} image(s)!`
          : `Batch #${executed.batch.id} executed & verified in main folder!`
      );
      clearSelected();
      await loadAll();
      await loadExplorer();
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Execution failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleUndo = async (batchId: number) => {
    if (!window.confirm(`Roll back Batch #${batchId}?`)) return;
    setBusy(true);
    setErrorMsg('');
    try {
      await api.post(`/undo/${batchId}`);
      setFeedback(`Batch #${batchId} rolled back.`);
      await loadAll();
      await loadExplorer();
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Rollback failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleStampSkuExplorer = async () => {
    if (selectedExplorerFiles.length === 0) return;
    setBusy(true);
    setErrorMsg('');
    try {
      const res = await api.post('/images/stamp-sku', {
        paths: selectedExplorerFiles,
        position: stampPosition,
        baseSkuOnly: stampBaseOnly,
      });
      setFeedback(`Printed SKU onto ${res.data.data.length} image(s) (originals backed up).`);
      setSelectedExplorerFiles([]);
      await loadExplorer();
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Failed to print SKU on image.');
    } finally {
      setBusy(false);
    }
  };

  const handleSeparateImageProcess = async () => {
    if (selectedExplorerFiles.length === 0) return;
    setBusy(true);
    setErrorMsg('');
    try {
      const res = await api.post('/images/process', {
        paths: selectedExplorerFiles,
        targetFormat: convertFmt,
        quality: Number(convertQuality),
        maxWidth: 1600,
      });
      setFeedback(`Processed ${res.data.data.length} image(s) to ${convertFmt.toUpperCase()} (originals backed up).`);
      setSelectedExplorerFiles([]);
      await loadExplorer();
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setErrorMsg(msg || 'Image conversion failed.');
    } finally {
      setBusy(false);
    }
  };

  const hasCollisions = preview?.items.some((i) => i.validationStatus !== 'VALID') ?? false;

  if (!authToken) {
    return (
      <div className="min-h-screen bg-cream-50 dark:bg-neutral-950 flex items-center justify-center p-4">
        <div className="w-full max-w-md bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-2xl p-8 shadow-xl space-y-5">
          <div className="flex items-center gap-3">
            <div className="h-11 w-11 rounded-xl bg-maroon-800 text-gold-400 font-bold flex items-center justify-center text-xs">
              SKU
            </div>
            <div>
              <h1 className="text-lg font-bold text-maroon-800 dark:text-gold-400">
                Automatic SKU Assigner
              </h1>
              <p className="text-xs text-neutral-500">Staff Sign In</p>
            </div>
          </div>

          {loginErr && (
            <div className="p-3 rounded-lg bg-red-50 dark:bg-red-950/50 border border-red-200 dark:border-red-800 text-xs text-red-700 dark:text-red-300">
              {loginErr}
            </div>
          )}

          <form onSubmit={handleLogin} className="space-y-4 text-xs">
            <div>
              <label className="block font-medium mb-1">Username</label>
              <div className="flex items-center gap-2 border border-neutral-300 dark:border-neutral-700 rounded-lg px-3 py-2">
                <UserIcon className="h-4 w-4 text-neutral-400" />
                <input
                  required
                  value={loginUser}
                  onChange={(e) => setLoginUser(e.target.value)}
                  placeholder="admin"
                  className="w-full bg-transparent outline-none text-sm"
                />
              </div>
            </div>
            <div>
              <label className="block font-medium mb-1">Password</label>
              <div className="flex items-center gap-2 border border-neutral-300 dark:border-neutral-700 rounded-lg px-3 py-2">
                <Lock className="h-4 w-4 text-neutral-400" />
                <input
                  type="password"
                  required
                  value={loginPass}
                  onChange={(e) => setLoginPass(e.target.value)}
                  placeholder="••••••••"
                  className="w-full bg-transparent outline-none text-sm"
                />
              </div>
            </div>
            <button
              type="submit"
              className="w-full py-2.5 rounded-lg bg-maroon-800 hover:bg-maroon-700 text-white font-semibold text-sm transition"
            >
              Sign In
            </button>
          </form>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-cream-50 dark:bg-neutral-950 flex flex-col">
      <header className="bg-maroon-800 dark:bg-maroon-900 text-white px-6 py-4 flex flex-wrap items-center justify-between gap-3 shadow">
        <div className="flex items-center gap-3">
          <div className="h-10 w-10 rounded-xl bg-gold-500 text-maroon-900 font-bold flex items-center justify-center">
            CB
          </div>
          <div>
            <h1 className="text-xl font-bold tracking-wide text-gold-400">Automatic SKU Assigner</h1>
            <p className="text-xs text-cream-200/80">
              Main Folder Sync • Smart Detection • Drag-to-Order • External Backup & Rollback
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2 text-xs">
          <input
            value={operatorName}
            onChange={(e) => setOperatorName(e.target.value)}
            title="User Name for Audit History"
            className="px-2.5 py-1.5 rounded-lg bg-maroon-900/70 border border-maroon-700 text-white w-32"
          />
          <button
            type="button"
            onClick={() => setDark((d) => !d)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-maroon-700 hover:bg-maroon-900 font-medium"
          >
            {dark ? <Sun className="h-4 w-4 text-gold-400" /> : <Moon className="h-4 w-4 text-gold-400" />}
            {dark ? 'Light' : 'Dark'}
          </button>
          <button
            type="button"
            onClick={handleLogout}
            title={`Signed in as ${authUser}`}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-maroon-900 hover:bg-black/40 font-medium"
          >
            <LogOut className="h-4 w-4 text-gold-400" />
            Logout
          </button>
        </div>
      </header>

      <main className="max-w-7xl w-full mx-auto p-5 space-y-4 flex-1">
        {/* Main Catalog Folder Path + Automatic Detection */}
        <form onSubmit={handleSaveRoot} className="bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-3 flex flex-wrap items-center gap-2 text-xs">
          <span className="font-semibold text-neutral-600 dark:text-neutral-300">Main Catalog Folder:</span>
          <input
            value={rootInput}
            onChange={(e) => setRootInput(e.target.value)}
            placeholder="e.g. C:\Users\madhu\Documents\formal_pants"
            className="flex-1 min-w-[240px] font-mono border border-neutral-300 dark:border-neutral-700 rounded-lg px-3 py-1.5 bg-transparent"
          />
          <button type="submit" className="px-4 py-1.5 rounded-lg bg-maroon-800 text-white font-semibold">
            Set Main Folder
          </button>
        </form>

        {detection && (
          <div className="bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-3 flex flex-wrap items-center justify-between gap-3 text-xs">
            <div className="flex flex-wrap items-center gap-3">
              <span className="font-semibold text-maroon-800 dark:text-gold-400">Auto-Detected:</span>
              <span>Categories: <b>{detection.mainCategories.join(', ') || 'None yet'}</b></span>
              <span>Folders: <b>{detection.productFolders.length}</b></span>
              {detection.detectedConventions.length > 0 && (
                <span>Conventions: <b>{detection.detectedConventions.join(', ')}</b></span>
              )}
              {detection.duplicateIdentifiers.length > 0 && (
                <span className="text-amber-500 inline-flex items-center gap-1 font-semibold">
                  <AlertTriangle className="h-3.5 w-3.5" />
                  {detection.duplicateIdentifiers.length} duplicate SKU(s)
                </span>
              )}
            </div>
            <button
              type="button"
              onClick={() => setQaForm((p) => ({ ...p, productId: detection.suggestedNextProductId }))}
              className="px-3 py-1 rounded-lg bg-gold-500/20 text-maroon-800 dark:text-gold-400 font-semibold border border-gold-500/40"
            >
              Use Next Suggested ID: {detection.suggestedNextProductId}
            </button>
          </div>
        )}

        {interrupted.length > 0 && (
          <div className="p-3 rounded-xl bg-amber-500/15 border border-amber-500/40 text-xs flex items-center justify-between">
            <span className="font-semibold text-amber-400">
              {interrupted.length} interrupted operation(s) detected from a previous session.
            </span>
            <button
              type="button"
              onClick={() => handleUndo(interrupted[0].batch.id)}
              className="px-3 py-1 rounded bg-amber-500 text-neutral-950 font-semibold"
            >
              Rollback Batch #{interrupted[0].batch.id}
            </button>
          </div>
        )}

        {/* 6 Tabs */}
        <div className="flex flex-wrap gap-2">
          {(
            [
              ['QUICK_ASSIGN', 'Quick Assign', Sparkles],
              ['BULK_RENAME', 'Bulk Rename', Layers],
              ['FOLDER_RENAME', 'Folder Rename', FolderEdit],
              ['SIMPLE_RENAME', 'Simple Rename', Type],
              ['EXPLORER', 'Main Folder Explorer', FolderOpen],
              ['HISTORY', 'Rename History', History],
            ] as [StudioTab, string, typeof Sparkles][]
          ).map(([key, label, Icon]) => (
            <button
              key={key}
              type="button"
              onClick={() => {
                setTab(key);
                setPreview(null);
                setErrorMsg('');
                setFeedback('');
                if (key === 'EXPLORER') loadExplorer();
              }}
              className={`inline-flex items-center gap-2 px-3.5 py-2 rounded-lg text-xs font-semibold transition ${
                tab === key
                  ? 'bg-maroon-800 text-white'
                  : 'bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800'
              }`}
            >
              <Icon className="h-4 w-4" />
              {label}
            </button>
          ))}
        </div>

        {errorMsg && (
          <div className="p-3 rounded-lg bg-red-50 dark:bg-red-950/50 border border-red-200 dark:border-red-800 text-xs text-red-700 dark:text-red-300">{errorMsg}</div>
        )}
        {feedback && (
          <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800 text-xs text-emerald-800 dark:text-emerald-300 flex items-center gap-2">
            <CheckCircle2 className="h-4 w-4" />
            {feedback}
          </div>
        )}

        {/* Tab 1 & 2: Quick Assign & Bulk Rename */}
        {(tab === 'QUICK_ASSIGN' || tab === 'BULK_RENAME') && (
          <div className="grid grid-cols-1 xl:grid-cols-12 gap-5 items-start">
            <form onSubmit={submitUploadPreview} className="xl:col-span-7 bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-5 space-y-4 text-xs">
              {tab === 'QUICK_ASSIGN' && templates.length > 0 && (
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-semibold text-neutral-400">Saved Templates:</span>
                  {templates.map((t) => (
                    <button
                      key={t.id}
                      type="button"
                      onClick={() => applyTemplate(t)}
                      className="px-2.5 py-1 rounded bg-neutral-800 hover:bg-maroon-800 text-gold-400 border border-neutral-700"
                    >
                      {t.templateName}
                    </button>
                  ))}
                </div>
              )}

              <label
                onDragOver={(e) => {
                  e.preventDefault();
                  setDraggingOver(true);
                }}
                onDragLeave={() => setDraggingOver(false)}
                onDrop={(e) => {
                  e.preventDefault();
                  setDraggingOver(false);
                  if (e.dataTransfer.files?.length) addFiles(e.dataTransfer.files);
                }}
                className={`block border-2 border-dashed rounded-xl p-6 text-center cursor-pointer transition ${
                  draggingOver ? 'border-gold-500 bg-gold-500/10' : 'border-maroon-700 hover:bg-neutral-800/40'
                }`}
              >
                <Upload className="h-6 w-6 mx-auto text-gold-400 mb-1" />
                <div className="font-semibold">Drag & drop images here (preserves original extensions)</div>
                <div className="text-[11px] text-neutral-400 mt-0.5">
                  Drag thumbnails on the right to set V1, V2, V3, OG order manually
                </div>
                <input type="file" multiple accept=".png,.jpg,.jpeg,.webp" className="hidden" onChange={handleFileSelect} />
              </label>

              {tab === 'QUICK_ASSIGN' ? (
                <div className="space-y-3">
                  <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
                    <div>
                      <label className="block font-medium mb-1">Subfolder / Category (Optional)</label>
                      <input value={qaForm.mainCategory} onChange={(e) => setQaForm({ ...qaForm, mainCategory: e.target.value })} placeholder="Blank = direct into Folder" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                    </div>
                    <div>
                      <label className="block font-medium mb-1">Folder Number (Optional)</label>
                      <input value={qaForm.folderNumber} onChange={(e) => setQaForm({ ...qaForm, folderNumber: e.target.value })} placeholder="Blank = direct into Main Folder" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                    </div>
                    <div>
                      <label className="block font-medium mb-1">Product Identifier</label>
                      <input value={qaForm.productId} onChange={(e) => setQaForm({ ...qaForm, productId: e.target.value })} className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                    </div>
                    <div>
                      <label className="block font-medium mb-1">Colour Code (Optional)</label>
                      <input value={qaForm.colourCode} onChange={(e) => setQaForm({ ...qaForm, colourCode: e.target.value })} placeholder="Blank = single colour" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                    </div>
                    <div>
                      <label className="block font-medium mb-1">Starting View</label>
                      <input type="number" min={1} value={qaForm.startView} onChange={(e) => setQaForm({ ...qaForm, startView: e.target.value })} className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                    </div>
                    <div className="flex items-end pb-2">
                      <label className="inline-flex items-center gap-2 font-medium">
                        <input type="checkbox" checked={qaForm.includeOg} onChange={(e) => setQaForm({ ...qaForm, includeOg: e.target.checked })} />
                        Include OG (last)
                      </label>
                    </div>
                  </div>
                  <div className="flex flex-wrap items-center gap-3 p-2.5 rounded-lg bg-neutral-800/50 border border-neutral-700">
                    <label className="inline-flex items-center gap-2 font-semibold text-gold-400">
                      <input type="checkbox" checked={printSkuAfterApply} onChange={(e) => setPrintSkuAfterApply(e.target.checked)} />
                      Print SKU Name on Image
                    </label>
                    {printSkuAfterApply && (
                      <>
                        <select value={stampPosition} onChange={(e) => setStampPosition(e.target.value)} className="border border-neutral-700 rounded px-2 py-1 bg-neutral-900">
                          <option value="BOTTOM_RIGHT">Bottom Right</option>
                          <option value="BOTTOM_LEFT">Bottom Left</option>
                          <option value="TOP_RIGHT">Top Right</option>
                          <option value="TOP_LEFT">Top Left</option>
                        </select>
                        <label className="inline-flex items-center gap-1.5">
                          <input type="checkbox" checked={stampBaseOnly} onChange={(e) => setStampBaseOnly(e.target.checked)} />
                          Base ID only (e.g. MF6)
                        </label>
                      </>
                    )}
                  </div>
                  <div className="flex flex-wrap items-center gap-2 pt-1">
                    <input
                      value={qaForm.templateName}
                      onChange={(e) => setQaForm({ ...qaForm, templateName: e.target.value })}
                      placeholder="Save as template name..."
                      className="border border-neutral-700 rounded-lg px-3 py-1.5 bg-transparent"
                    />
                    <button type="button" onClick={handleSaveTemplate} className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-neutral-700 hover:bg-neutral-800">
                      <Save className="h-3.5 w-3.5" />
                      Save Template
                    </button>
                  </div>
                </div>
              ) : (
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <div>
                    <label className="block font-medium mb-1">Main Category</label>
                    <input value={bulkForm.mainCategory} onChange={(e) => setBulkForm({ ...bulkForm, mainCategory: e.target.value })} className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                  </div>
                  <div>
                    <label className="block font-medium mb-1">Folder Number</label>
                    <input value={bulkForm.folderNumber} onChange={(e) => setBulkForm({ ...bulkForm, folderNumber: e.target.value })} className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                  </div>
                  <div>
                    <label className="block font-medium mb-1">Product / Custom Prefix</label>
                    <input value={bulkForm.customPrefix} onChange={(e) => setBulkForm({ ...bulkForm, customPrefix: e.target.value })} className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                  </div>
                  <div>
                    <label className="block font-medium mb-1">Colour Code (Optional)</label>
                    <input value={bulkForm.colourCode} onChange={(e) => setBulkForm({ ...bulkForm, colourCode: e.target.value })} placeholder="Optional" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
                  </div>
                </div>
              )}

              <div className="flex flex-wrap items-center gap-3">
                <button type="submit" disabled={busy} className="px-4 py-2 rounded-lg bg-gold-500 text-maroon-900 font-semibold">
                  Generate Live Preview
                </button>
                {tab === 'BULK_RENAME' && detection && detection.productFolders.length > 0 && (
                  <div className="flex flex-wrap items-center gap-2 border-l border-neutral-700 pl-3">
                    <select value={inPlaceFolder} onChange={(e) => setInPlaceFolder(e.target.value)} className="border border-neutral-700 rounded-lg px-2 py-1.5 bg-neutral-800">
                      {detection.productFolders.map((f) => <option key={f} value={f}>{f}</option>)}
                    </select>
                    <button type="button" disabled={busy} onClick={submitInPlace} className="px-4 py-2 rounded-lg bg-maroon-800 text-white font-semibold">
                      Rename Directly in Folder
                    </button>
                  </div>
                )}
              </div>
            </form>

            {/* Right: Side-by-side thumbnails with drag-to-reorder + per-image custom SKU */}
            <div className="xl:col-span-5 bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-4 space-y-3">
              <div className="flex items-center justify-between">
                <h2 className="text-xs font-bold uppercase text-gold-400">
                  All Selected Items ({selectedImages.length}) — Drag to Reorder
                </h2>
                {selectedImages.length > 0 && (
                  <button type="button" onClick={clearSelected} className="text-[11px] text-red-400 hover:underline">
                    Clear All
                  </button>
                )}
              </div>

              {selectedImages.length === 0 ? (
                <div className="py-12 text-center text-xs text-neutral-500 border border-dashed border-neutral-800 rounded-lg">
                  Drop images on the left to arrange V1, V2, V3, OG order and customize individual SKUs.
                </div>
              ) : (
                <div className="space-y-2 max-h-[460px] overflow-y-auto pr-1">
                  {selectedImages.map((item, idx) => (
                    <div
                      key={item.id}
                      draggable
                      onDragStart={() => setDragIdx(idx)}
                      onDragOver={(e) => e.preventDefault()}
                      onDrop={() => {
                        if (dragIdx !== null) moveSelected(dragIdx, idx);
                        setDragIdx(null);
                      }}
                      className="flex items-center gap-3 p-2.5 rounded-lg border border-neutral-800 bg-neutral-800/50 text-xs cursor-grab active:cursor-grabbing"
                    >
                      <img src={item.previewUrl} alt={item.file.name} className="h-14 w-14 rounded-lg object-cover border border-neutral-700 shrink-0" />
                      <div className="min-w-0 flex-1 space-y-1">
                        <input
                          value={item.customName ?? liveProposedNames[idx]}
                          onChange={(e) => {
                            const val = e.target.value;
                            setSelectedImages((prev) =>
                              prev.map((x) => (x.id === item.id ? { ...x, customName: val } : x))
                            );
                          }}
                          className="w-full font-mono font-bold text-gold-400 bg-neutral-900 border border-neutral-700 rounded px-2 py-0.5"
                        />
                        <div className="text-[11px] text-neutral-400 truncate">Original: {item.file.name}</div>
                      </div>
                      <div className="flex flex-col gap-1">
                        <button type="button" onClick={() => moveSelected(idx, idx - 1)} disabled={idx === 0} className="p-1 rounded hover:bg-neutral-700 disabled:opacity-30">
                          <ArrowUp className="h-3 w-3" />
                        </button>
                        <button type="button" onClick={() => moveSelected(idx, idx + 1)} disabled={idx === selectedImages.length - 1} className="p-1 rounded hover:bg-neutral-700 disabled:opacity-30">
                          <ArrowDown className="h-3 w-3" />
                        </button>
                      </div>
                      <button type="button" onClick={() => removeSelected(item.id)} className="p-1 rounded hover:bg-red-950 text-red-400">
                        <X className="h-4 w-4" />
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {/* Tab 3: Folder Rename */}
        {tab === 'FOLDER_RENAME' && (
          <form onSubmit={submitFolderPreview} className="bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-5 space-y-4 text-xs">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label className="block font-medium mb-1">Select Existing Folder</label>
                <select value={folderForm.oldFolder} onChange={(e) => setFolderForm({ ...folderForm, oldFolder: e.target.value })} className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-neutral-800">
                  <option value="">Select folder...</option>
                  {detection?.productFolders.map((f) => <option key={f} value={f}>{f}</option>)}
                </select>
              </div>
              <div>
                <label className="block font-medium mb-1">New Folder Name</label>
                <input required value={folderForm.newFolderName} onChange={(e) => setFolderForm({ ...folderForm, newFolderName: e.target.value })} placeholder="e.g., MS2" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
              </div>
            </div>
            <button type="submit" disabled={busy || !folderForm.oldFolder} className="px-4 py-2 rounded-lg bg-gold-500 text-maroon-900 font-semibold">
              Preview Folder Rename & Affected Paths
            </button>
          </form>
        )}

        {/* Tab 4: Simple Rename (No SKUs) */}
        {tab === 'SIMPLE_RENAME' && (
          <form onSubmit={submitSimplePreview} className="bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-5 space-y-4 text-xs">
            <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
              <div>
                <label className="block font-medium mb-1">Target Folder</label>
                <select value={simpleForm.sourceFolder} onChange={(e) => setSimpleForm({ ...simpleForm, sourceFolder: e.target.value })} className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-neutral-800">
                  <option value="">Root folder</option>
                  {detection?.productFolders.map((f) => <option key={f} value={f}>{f}</option>)}
                </select>
              </div>
              <div>
                <label className="block font-medium mb-1">Add Prefix</label>
                <input value={simpleForm.prefix} onChange={(e) => setSimpleForm({ ...simpleForm, prefix: e.target.value })} placeholder="Optional prefix" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
              </div>
              <div>
                <label className="block font-medium mb-1">Add Suffix</label>
                <input value={simpleForm.suffix} onChange={(e) => setSimpleForm({ ...simpleForm, suffix: e.target.value })} placeholder="Optional suffix" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
              </div>
              <div>
                <label className="block font-medium mb-1">Find Text</label>
                <input value={simpleForm.findText} onChange={(e) => setSimpleForm({ ...simpleForm, findText: e.target.value })} placeholder="e.g. IMG_" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
              </div>
              <div>
                <label className="block font-medium mb-1">Replace With</label>
                <input value={simpleForm.replaceText} onChange={(e) => setSimpleForm({ ...simpleForm, replaceText: e.target.value })} placeholder="Replacement" className="w-full border border-neutral-700 rounded-lg px-3 py-2 bg-transparent" />
              </div>
              <div className="flex items-end pb-2">
                <label className="inline-flex items-center gap-2 font-medium">
                  <input type="checkbox" checked={simpleForm.addSequence} onChange={(e) => setSimpleForm({ ...simpleForm, addSequence: e.target.checked })} />
                  Add Sequence (_1, _2...)
                </label>
              </div>
            </div>
            <button type="submit" disabled={busy} className="px-4 py-2 rounded-lg bg-gold-500 text-maroon-900 font-semibold">
              Preview Simple Rename (Preserves Extensions)
            </button>
          </form>
        )}

        {/* Tab 5: Main Folder Explorer & Separate Image Processing */}
        {tab === 'EXPLORER' && explorer && (
          <div className="bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-5 space-y-4 text-xs">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <button type="button" onClick={() => loadExplorer('')} className="px-2.5 py-1 rounded bg-neutral-800 text-gold-400 font-semibold">
                  Root
                </button>
                {explorer.currentPath && (
                  <span className="font-mono text-neutral-300">/ {explorer.currentPath}</span>
                )}
              </div>
              <div className="flex items-center gap-2">
                <Search className="h-4 w-4 text-neutral-400" />
                <input
                  value={explorerSearch}
                  onChange={(e) => {
                    setExplorerSearch(e.target.value);
                    loadExplorer(explorerPath, e.target.value);
                  }}
                  placeholder="Search filenames..."
                  className="border border-neutral-700 rounded-lg px-3 py-1.5 bg-transparent"
                />
              </div>
            </div>

            {explorer.subfolders.length > 0 && (
              <div className="flex flex-wrap gap-2">
                {explorer.subfolders.map((sf) => (
                  <button
                    key={sf}
                    type="button"
                    onClick={() => loadExplorer(sf)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-neutral-800 hover:bg-maroon-800 border border-neutral-700"
                  >
                    <Folder className="h-3.5 w-3.5 text-gold-400" />
                    {sf}
                  </button>
                ))}
              </div>
            )}

            {selectedExplorerFiles.length > 0 && (
              <div className="p-3 rounded-lg bg-maroon-900/40 border border-maroon-700 flex flex-wrap items-center justify-between gap-2">
                <span className="font-semibold text-gold-400">
                  {selectedExplorerFiles.length} image(s) selected for Separate Image Processing
                </span>
                <div className="flex flex-wrap items-center gap-2">
                  <select value={stampPosition} onChange={(e) => setStampPosition(e.target.value)} className="border border-neutral-700 rounded px-2 py-1 bg-neutral-800">
                    <option value="BOTTOM_RIGHT">Bottom Right</option>
                    <option value="BOTTOM_LEFT">Bottom Left</option>
                    <option value="TOP_RIGHT">Top Right</option>
                    <option value="TOP_LEFT">Top Left</option>
                  </select>
                  <button type="button" disabled={busy} onClick={handleStampSkuExplorer} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-maroon-800 text-white font-semibold border border-gold-500/40">
                    <Type className="h-3.5 w-3.5" />
                    Print SKU on Image
                  </button>
                  <select value={convertFmt} onChange={(e) => setConvertFmt(e.target.value)} className="border border-neutral-700 rounded px-2 py-1 bg-neutral-800">
                    <option value="jpg">JPG</option>
                    <option value="png">PNG</option>
                    <option value="webp">WEBP</option>
                  </select>
                  <input value={convertQuality} onChange={(e) => setConvertQuality(e.target.value)} className="w-16 border border-neutral-700 rounded px-2 py-1 bg-transparent" title="Quality 0.4-0.95" />
                  <button type="button" disabled={busy} onClick={handleSeparateImageProcess} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-gold-500 text-maroon-900 font-semibold">
                    <ImageIcon className="h-3.5 w-3.5" />
                    Compress / Convert
                  </button>
                </div>
              </div>
            )}

            <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-6 gap-3">
              {explorer.files.map((f) => {
                const checked = selectedExplorerFiles.includes(f.relativePath);
                return (
                  <div key={f.relativePath} className={`border rounded-lg p-2 space-y-1.5 ${checked ? 'border-gold-500 bg-gold-500/10' : 'border-neutral-800 bg-neutral-800/40'}`}>
                    {f.isImage && (
                      <img
                        src={`/api/sku-studio/explorer/image?path=${encodeURIComponent(f.relativePath)}&token=${encodeURIComponent(authToken || '')}`}
                        alt={f.name}
                        className="h-24 w-full object-cover rounded"
                      />
                    )}
                    <div className="font-mono font-semibold truncate" title={f.name}>{f.name}</div>
                    <div className="flex items-center justify-between text-[10px] text-neutral-400">
                      <span>{f.detectedBaseSku || 'No SKU'}</span>
                      {f.isImage && (
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() =>
                            setSelectedExplorerFiles((prev) =>
                              checked ? prev.filter((p) => p !== f.relativePath) : [...prev, f.relativePath]
                            )
                          }
                        />
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        )}

        {/* Shared Live Preview Table */}
        {preview && tab !== 'HISTORY' && tab !== 'EXPLORER' && (
          <div className="bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-5 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 className="text-sm font-bold text-gold-400">
                  Live Preview — Batch #{preview.batch.id} ({preview.batch.status})
                </h2>
                <p className="text-xs text-neutral-400">Destination: {preview.batch.targetFolder}</p>
              </div>
              {preview.batch.status === 'PREVIEW' ? (
                <button type="button" disabled={busy || hasCollisions} onClick={handleExecute} className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-maroon-800 hover:bg-maroon-700 text-white text-xs font-semibold disabled:opacity-40">
                  <Play className="h-3.5 w-3.5" />
                  Confirm & Apply to Main Folder
                </button>
              ) : preview.batch.status === 'EXECUTED' && (
                <button type="button" onClick={() => handleDownloadZip(preview.batch.id)} className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-gold-500 text-maroon-900 text-xs font-semibold">
                  <Download className="h-3.5 w-3.5" />
                  Download ZIP
                </button>
              )}
            </div>

            <div className="overflow-x-auto border border-neutral-800 rounded-lg">
              <table className="w-full text-left text-xs">
                <thead className="bg-neutral-800 uppercase">
                  <tr>
                    <th className="px-3 py-2">Original Filename</th>
                    <th className="px-3 py-2">Proposed Filename (Editable)</th>
                    <th className="px-3 py-2">Full Target Path</th>
                    <th className="px-3 py-2">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-800">
                  {preview.items.map((it) => (
                    <tr key={it.id}>
                      <td className="px-3 py-2 font-mono">{it.oldFilename}</td>
                      <td className="px-3 py-2">
                        {preview.batch.status === 'PREVIEW' ? (
                          <input
                            defaultValue={it.newFilename}
                            onBlur={(e) => {
                              if (e.target.value !== it.newFilename) handleOverride(it.id, e.target.value);
                            }}
                            className="font-mono border border-neutral-700 rounded px-2 py-1 bg-transparent w-full max-w-xs"
                          />
                        ) : (
                          <span className="font-mono font-semibold">{it.newFilename}</span>
                        )}
                      </td>
                      <td className="px-3 py-2 font-mono text-neutral-400 truncate max-w-xs" title={it.newFullPath}>
                        {it.newFullPath || it.newFolder}
                      </td>
                      <td className="px-3 py-2">
                        <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold ${it.validationStatus === 'VALID' ? 'bg-emerald-950 text-emerald-300' : 'bg-red-950 text-red-300'}`}>
                          {it.validationStatus}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* Tab 6: Rename History */}
        {tab === 'HISTORY' && (
          <div className="bg-white dark:bg-neutral-900 border border-neutral-200 dark:border-neutral-800 rounded-xl p-5 space-y-3">
            <h2 className="text-sm font-bold text-gold-400">Rename & Operation History ({history.length})</h2>
            {history.length === 0 ? (
              <p className="text-xs text-neutral-400">No operations recorded yet.</p>
            ) : (
              <div className="space-y-3 text-xs">
                {history.map(({ batch, items }) => (
                  <div key={batch.id} className="border border-neutral-800 rounded-lg p-4 space-y-2">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <span className="font-bold">Batch #{batch.id}</span> • {batch.operationType} •{' '}
                        <span className="font-mono">{batch.targetFolder}</span> ({batch.status}) • By:{' '}
                        <b>{batch.performedByUser || 'Store Staff'}</b>
                      </div>
                      {(batch.status === 'EXECUTED' || batch.status === 'INTERRUPTED') && (
                        <div className="flex items-center gap-2">
                          {batch.status === 'EXECUTED' && (
                            <button type="button" onClick={() => handleDownloadZip(batch.id)} className="inline-flex items-center gap-1 px-3 py-1 rounded bg-gold-500 text-maroon-900 font-semibold">
                              <Download className="h-3 w-3" />
                              Download ZIP
                            </button>
                          )}
                          <button type="button" onClick={() => handleUndo(batch.id)} className="inline-flex items-center gap-1 px-3 py-1 rounded bg-amber-500 text-neutral-950 font-semibold">
                            <RotateCcw className="h-3 w-3" />
                            Undo
                          </button>
                        </div>
                      )}
                    </div>
                    <div className="text-[11px] text-neutral-400 space-y-0.5">
                      {items.map((i) => (
                        <div key={i.id} className="font-mono">
                          {i.oldFullPath || i.oldFilename} → {i.newFullPath || i.newFilename}
                        </div>
                      ))}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
      </main>
    </div>
  );
}
