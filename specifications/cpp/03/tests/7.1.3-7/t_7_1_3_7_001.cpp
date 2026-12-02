#include <cassert>

int main() {
    int i = 1;
    typedef int& RI;
    RI r = i;
    r = 2;
    assert(i == 2);
    return 0;
}
