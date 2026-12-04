#include <cassert>

static bool ready = false;
struct Init {
    Init() { ready = true; }
};
Init init;

int main() {
    assert(ready);
    return 0;
}
