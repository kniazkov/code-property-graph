#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.setf(std::ios_base::oct, std::ios_base::basefield);
    out << 8;
    assert(out.str() == "10");
    return 0;
}
