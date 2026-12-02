#include <cassert>

int main() {
    bool flag = true;
    int promoted = flag;
    assert(promoted == 1);
    return 0;
}
