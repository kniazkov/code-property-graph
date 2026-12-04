#include <cassert>

int main() {
    int* p = new int(2);
    delete p;
    delete static_cast<int*>(0);
    assert(true);
    return 0;
}
