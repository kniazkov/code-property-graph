#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("true");
    in.setf(std::ios_base::boolalpha);
    bool v = false;
    in >> v;
    assert(v == true);
    return 0;
}
