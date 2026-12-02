#include <cassert>

int counter() {
    static int calls = 0;
    calls++;
    return calls;
}

int main() {
    assert(counter() == 1);
    assert(counter() == 2);
    return 0;
}
