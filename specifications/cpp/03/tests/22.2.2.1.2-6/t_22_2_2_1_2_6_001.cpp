#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("0x10");
    void* p = 0;
    in >> p;
    assert(p != 0 || in.fail());
    return 0;
}
