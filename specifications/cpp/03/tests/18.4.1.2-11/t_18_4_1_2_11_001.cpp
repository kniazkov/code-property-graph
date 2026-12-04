#include <cassert>

int main() {
    int* p = 0;
    delete[] p;
    assert(true);
    return 0;
}
