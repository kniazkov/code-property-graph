#include <cassert>

int main() {
    int* pointer = new int[3];
    pointer[0] = 1;
    assert(pointer[0] == 1);
    delete[] pointer;
    return 0;
}
