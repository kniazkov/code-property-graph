#include <cassert>

int main() {
    int* p = new int[2];
    delete[] p;
    assert(true);
    return 0;
}
