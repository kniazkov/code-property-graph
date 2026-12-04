#include <cassert>

int main() {
    int* p = new int(2);
    assert(*p == 2);
    delete p;
    return 0;
}
