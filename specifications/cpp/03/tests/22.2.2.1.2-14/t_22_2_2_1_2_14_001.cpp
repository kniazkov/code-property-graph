#include <cassert>
#include <sstream>

int main() {
    std::istringstream a("0");
    bool x = true;
    a >> x;
    assert(x == false);
    std::istringstream b("2");
    bool y = false;
    b >> y;
    assert(b.fail());
    return 0;
}
