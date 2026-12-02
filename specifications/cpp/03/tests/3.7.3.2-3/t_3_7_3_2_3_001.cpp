#include <cassert>

int main() {
    int* p = 0;
    delete p;
    assert(p == 0);
    return 0;
}
