#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("17");
    in.setf(std::ios_base::oct, std::ios_base::basefield);
    int v = 0;
    in >> v;
    assert(v == 15);
    return 0;
}
