
(() => {
    // Éviter de créer plusieurs connexions SSE sur la même page
    if (window.notificationStream) {
        return;
    }

    const style = document.createElement("style");

    style.textContent = `
        #notification-bell {
            position: fixed;
            top: 18px;
            right: 22px;
            z-index: 9998;
            border: none;
            border-radius: 50%;
            width: 46px;
            height: 46px;
            background: #263b59;
            color: white;
            font-size: 21px;
            cursor: pointer;
        }

        #notification-count {
            position: absolute;
            top: -5px;
            right: -5px;
            min-width: 18px;
            height: 18px;
            padding: 2px;
            border-radius: 50%;
            background: #dc3545;
            color: white;
            font-size: 11px;
            display: none;
            align-items: center;
            justify-content: center;
        }

        #notification-toasts {
            position: fixed;
            top: 75px;
            right: 20px;
            z-index: 9999;
            width: 320px;
        }

        .notification-toast {
            background: white;
            color: #222;
            border-left: 5px solid #64748b;
            border-radius: 7px;
            padding: 13px;
            margin-bottom: 10px;
            box-shadow: 0 3px 12px rgba(0,0,0,.18);
            font-family: Arial, sans-serif;
        }

        .notification-toast.CRITICAL {
            border-left-color: #dc3545;
        }

        .notification-toast.WARN {
            border-left-color: #f0ad4e;
        }

        .notification-toast.INFO {
            border-left-color: #198754;
        }

        .notification-toast strong {
            display: block;
            margin-bottom: 5px;
        }
    `;

    document.head.appendChild(style);

    const bell = document.createElement("button");
    bell.id = "notification-bell";
    bell.type = "button";
    bell.setAttribute("aria-label", "Voir les notifications");
    bell.innerHTML = `&#128276;<span id="notification-count">0</span>`;

    bell.addEventListener("click", () => {
        window.location.href = "notifications.html";
    });

    const toastContainer = document.createElement("div");
    toastContainer.id = "notification-toasts";

    document.body.appendChild(bell);
    document.body.appendChild(toastContainer);

    const countElement =
        document.getElementById("notification-count");

    let notificationCount = 0;

    function showNotification(data) {
        notificationCount++;

        countElement.textContent =
            notificationCount > 99 ? "99+" : notificationCount;

        countElement.style.display = "flex";

        const toast = document.createElement("div");

        const level = ["INFO", "WARN", "CRITICAL"].includes(data.level)
            ? data.level
            : "INFO";

        toast.className = "notification-toast " + level;

        const title = document.createElement("strong");
        title.textContent = level + " - " + (data.source || "Serveur");

        const message = document.createElement("div");
        message.textContent = data.message || "Nouvelle notification";

        const date = document.createElement("small");
        date.textContent = new Date(
            Number(data.timestamp) || Date.now()
        ).toLocaleString();

        toast.appendChild(title);
        toast.appendChild(message);
        toast.appendChild(date);

        toastContainer.prepend(toast);

        setTimeout(() => {
            toast.remove();
        }, 7000);
    }

    const stream = new EventSource("notifications/stream");

    window.notificationStream = stream;

    stream.addEventListener("notification", (event) => {
        try {
            const data = JSON.parse(event.data);
            showNotification(data);
        } catch (error) {
            console.error("Notification invalide :", error);
        }
    });

    stream.onerror = () => {
        console.warn("Connexion aux notifications interrompue. Reconnexion...");
    };
})();
