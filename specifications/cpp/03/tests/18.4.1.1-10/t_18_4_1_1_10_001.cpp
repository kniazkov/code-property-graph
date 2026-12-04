#include <cassert>

int main() {
    int* p = new int(1);
    delete p;
    assert(true);
    return 0;
}
