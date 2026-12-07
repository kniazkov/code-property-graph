#include <cassert>
#include <sstream>

int main() {
    std::ostringstream a;
    a.setf(std::ios_base::boolalpha);
    a << true;
    assert(a.str() == "true");
    std::ostringstream b;
    b << false;
    assert(b.str() == "0");
    return 0;
}
