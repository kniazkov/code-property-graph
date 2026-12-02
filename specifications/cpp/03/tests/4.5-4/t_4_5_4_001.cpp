#include <cassert>

int main() {
    bool yes = true;
    bool no = false;
    assert(static_cast<int>(yes) == 1);
    assert(static_cast<int>(no) == 0);
    return 0;
}
