#include <cassert>

int main() {
    try {
        throw 1;
    } catch (int& x) {
        x = 2;
        try { throw; } catch (int y) { assert(y == 2); }
    }
    return 0;
}
