#include <cassert>

int main() {
    int* pointer = new int;
    assert(pointer != 0);
    delete pointer;
    return 0;
}
