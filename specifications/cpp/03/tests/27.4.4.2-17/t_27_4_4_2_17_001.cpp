#include <sstream>

static int erased = 0;

static void cb(std::ios_base::event e, std::ios_base&, int) {
    if (e == std::ios_base::erase_event) {
        ++erased;
    }
}

int main() {
    std::ostringstream a;
    std::ostringstream b;
    b.register_callback(cb, 0);
    b.copyfmt(a);
    return (erased >= 1) ? 0 : 1;
}
