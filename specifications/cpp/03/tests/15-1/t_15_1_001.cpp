#include <cassert>

int main() {
    try {
        throw 1;
    } catch (int) {
        assert(true);
    }
    return 0;
}
