(function () {
    "use strict";
    var container = document.getElementById("servers-container");
    var status = document.getElementById("connection-status");
    var modal = document.getElementById("server-modal");
    var details = document.getElementById("server-details");

    function cpuClass(cpu, state) {
        if (state !== "UP") return "down";
        if (cpu < 40) return "low";
        if (cpu < 60) return "medium";
        if (cpu < 80) return "high";
        return "critical";
    }

    function addLine(parent, label, value) {
        var p = document.createElement("p");
        p.textContent = label + " : " + value;
        parent.appendChild(p);
    }

    function showDetails(server) {
        details.textContent = "";
        addLine(details, "Nom", server.name);
        addLine(details, "URL", server.url);
        addLine(details, "Statut", server.status);
        addLine(details, "CPU", Number(server.cpuUsage || 0).toFixed(2) + " %");
        addLine(details, "Mémoire", Number(server.memoryUsage || 0).toFixed(2) + " %");
        addLine(details, "Latence", server.latency < 0 ? "—" :
            Number(server.latency).toFixed(2) + " ms");
        addLine(details, "Dernière mesure", server.lastMeasurement
            ? new Date(Number(server.lastMeasurement)).toLocaleString("fr-FR") : "Aucune mesure");
        modal.style.display = "block";
        document.getElementById("close-modal").focus();
    }

    function makeCard(server) {
        var card = document.createElement("article");
        card.className = "server-card " + cpuClass(Number(server.cpuUsage), server.status);
        card.tabIndex = 0;
        card.setAttribute("role", "button");
        var title = document.createElement("h3");
        title.textContent = server.name;
        card.appendChild(title);
        addLine(card, "Statut", server.status);
        addLine(card, "CPU", Number(server.cpuUsage || 0).toFixed(1) + " %");
        addLine(card, "Mémoire", Number(server.memoryUsage || 0).toFixed(1) + " %");
        addLine(card, "Latence", server.latency < 0 ? "—" :
            Number(server.latency).toFixed(1) + " ms");
        card.addEventListener("click", function () { showDetails(server); });
        card.addEventListener("keydown", function (event) {
            if (event.key === "Enter" || event.key === " ") {
                event.preventDefault();
                showDetails(server);
            }
        });
        return card;
    }

    function loadServers() {
        fetch("remote/servers", { headers: { "Accept": "application/json" } })
            .then(function (response) {
                if (!response.ok) throw new Error("HTTP " + response.status);
                return response.json();
            })
            .then(function (servers) {
                container.textContent = "";
                servers.forEach(function (server) {
                    container.appendChild(makeCard(server));
                });
                status.textContent = servers.length + " serveur(s) — dernière actualisation : "
                    + new Date().toLocaleTimeString("fr-FR");
            })
            .catch(function (error) {
                status.textContent = "Erreur de connexion : " + error.message;
            });
    }

    document.getElementById("close-modal").addEventListener("click", function () {
        modal.style.display = "none";
    });
    modal.addEventListener("click", function (event) {
        if (event.target === modal) modal.style.display = "none";
    });
    document.addEventListener("keydown", function (event) {
        if (event.key === "Escape") modal.style.display = "none";
    });

    loadServers();
    window.setInterval(loadServers, 5000);
})();
