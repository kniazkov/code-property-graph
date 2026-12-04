#include <cassert>

int main() {
    int r = 0;
    try {
        r = 1;
    } catch (...) {
    }
    assert(r == 1);
    return 0;
}
