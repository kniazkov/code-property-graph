#include <cassert>
#include <exception>

void handler() { }

int main() {
    std::set_terminate(handler);
    assert(true);
    return 0;
}
