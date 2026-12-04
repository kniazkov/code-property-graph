#include <cassert>

int main() {
    int* p = new int(4);
    assert(*p == 4);
    delete p;
    return 0;
}
