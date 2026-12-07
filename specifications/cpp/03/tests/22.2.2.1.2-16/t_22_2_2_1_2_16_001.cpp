#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("false");
    in.setf(std::ios_base::boolalpha);
    bool v = true;
    in >> v;
    assert(v == false);
    assert(!in.fail());
    return 0;
}
