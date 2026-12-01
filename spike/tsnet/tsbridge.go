// Package tsbridge is the spike for #59: embed a Tailscale node in the app
// with tsnet, so the phone reaches the router over the tailnet without the
// Tailscale app and without using the phone's VPN slot.
package tsbridge

import (
	"context"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"strconv"
	"strings"
	"sync"
	"time"

	"tailscale.com/net/netmon"
	"tailscale.com/tsnet"
)

var (
	mu  sync.Mutex
	srv *tsnet.Server
	hc  *http.Client

	ifMu   sync.Mutex
	ifList []netmon.Interface
)

func init() {
	// Android 11+ forbids the netlink query Tailscale's monitor uses to learn
	// the phone is online. The app reads the interfaces with Java and hands
	// them over through SetInterfaces.
	netmon.RegisterInterfaceGetter(func() ([]netmon.Interface, error) {
		ifMu.Lock()
		defer ifMu.Unlock()
		return append([]netmon.Interface(nil), ifList...), nil
	})
}

// SetInterfaces receives "name|index|mtu|flags|addr/prefix,addr/prefix" lines.
func SetInterfaces(spec string) {
	var list []netmon.Interface
	for _, line := range strings.Split(strings.TrimSpace(spec), "\n") {
		f := strings.Split(line, "|")
		if len(f) != 5 {
			continue
		}
		idx, _ := strconv.Atoi(f[1])
		mtu, _ := strconv.Atoi(f[2])
		var flags net.Flags
		for _, c := range f[3] {
			switch c {
			case 'u':
				flags |= net.FlagUp | net.FlagRunning
			case 'l':
				flags |= net.FlagLoopback
			}
		}
		var addrs []net.Addr
		for _, a := range strings.Split(f[4], ",") {
			if p, err := netip.ParsePrefix(strings.TrimSpace(a)); err == nil {
				addrs = append(addrs, &net.IPNet{IP: p.Addr().AsSlice(), Mask: net.CIDRMask(p.Bits(), p.Addr().BitLen())})
			}
		}
		list = append(list, netmon.Interface{Interface: &net.Interface{Name: f[0], Index: idx, MTU: mtu, Flags: flags}, AltAddrs: addrs})
	}
	ifMu.Lock()
	ifList = list
	ifMu.Unlock()
}

// Start brings up the node. authKey is a Tailscale auth key; dir is the state
// directory (the app's files dir); hostname is the name in the tailnet.
func Start(authKey, dir, hostname, controlURL string) error {
	mu.Lock()
	defer mu.Unlock()
	if srv != nil {
		return nil
	}
	s := &tsnet.Server{
		Hostname: hostname,
		Dir:      dir,
		AuthKey:  authKey,
		Logf:     func(string, ...any) {},
	}
	if controlURL != "" {
		s.ControlURL = controlURL
	}
	ctx, cancel := context.WithTimeout(context.Background(), 90*time.Second)
	defer cancel()
	if _, err := s.Up(ctx); err != nil {
		_ = s.Close()
		return err
	}
	srv = s
	hc = s.HTTPClient()
	return nil
}

// Response is what the app gets back from Get (gomobile allows at most two
// return values, so status and body travel together).
type Response struct {
	Status int
	Body   string
}

// Get fetches url through the tailnet.
func Get(url string) (*Response, error) {
	mu.Lock()
	c := hc
	mu.Unlock()
	if c == nil {
		return nil, fmt.Errorf("node not started")
	}
	resp, err := c.Get(url)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return nil, err
	}
	return &Response{Status: resp.StatusCode, Body: string(body)}, nil
}

// Status reports the node's addresses, for the spike UI.
func Status() (string, error) {
	mu.Lock()
	s := srv
	mu.Unlock()
	if s == nil {
		return "", fmt.Errorf("node not started")
	}
	ip4, _ := s.TailscaleIPs()
	if !ip4.IsValid() {
		return "", fmt.Errorf("no tailnet address yet")
	}
	return ip4.String(), nil
}

// Stop shuts the node down.
func Stop() {
	mu.Lock()
	defer mu.Unlock()
	if srv != nil {
		_ = srv.Close()
		srv, hc = nil, nil
	}
}

var _ = http.MethodGet
