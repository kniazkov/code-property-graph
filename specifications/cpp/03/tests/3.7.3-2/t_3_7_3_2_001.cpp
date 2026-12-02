#include <cassert>

int main() {
    int* p = new int(1);
    assert(*p == 1);
    delete p;
    return 0;
}
