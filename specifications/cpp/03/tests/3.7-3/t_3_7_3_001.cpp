#include <cassert>

int count() {
    static int calls = 0;
    return ++calls;
}

int main() {
    assert(count() == 1);
    return 0;
}
