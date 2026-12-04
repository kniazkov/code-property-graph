#include <cassert>
#include <csignal>

extern "C" void handler(int) { }

int main() {
    std::signal(SIGINT, handler);
    assert(true);
    return 0;
}
