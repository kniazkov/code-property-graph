#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.setf(std::ios_base::hex, std::ios_base::basefield);
    out.setf(std::ios_base::showbase);
    out << 255;
    assert(out.str() == "0xff");
    return 0;
}
