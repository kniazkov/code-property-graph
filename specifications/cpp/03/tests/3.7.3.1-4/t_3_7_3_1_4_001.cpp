#include <cassert>

int main() {
    int* p = new int(5);
    assert(*p == 5);
    delete p;
    return 0;
}
