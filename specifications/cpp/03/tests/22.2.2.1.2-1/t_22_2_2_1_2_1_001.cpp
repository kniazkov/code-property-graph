#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("ff");
    in.setf(std::ios_base::hex, std::ios_base::basefield);
    int v = 0;
    in >> v;
    assert(v == 255);
    return 0;
}
