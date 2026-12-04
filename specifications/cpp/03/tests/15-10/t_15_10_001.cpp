#include <cassert>

int main() {
    bool caught = false;
    try {
        throw 1;
    } catch (...) {
        caught = true;
    }
    assert(caught);
    return 0;
}
