package app.drop.palette

/** Everything the command palette and the spaces menus can open or start. */
enum class CommandId {
    NewNote,
    NewTask,
    VoiceDump,
    PaperCapture,
    Search,
    ShowAll,
    ShowTasks,
    ShowLinks,
    ShowPinned,
    Resurface,
    Projects,
    DailyLog,
    Canvas,
    Trash,
    Settings,
    Vault,
    NewFromTemplate,
    Templates,
    Collections,
    Health,
    Portability,

    /** New in 0.11: not in 0.10.0. */
    Review,
}
