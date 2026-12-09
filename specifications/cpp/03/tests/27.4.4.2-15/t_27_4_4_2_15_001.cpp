#include <sstream>

int main() {
    std::ostringstream a;
    std::ostringstream b;
    a.setf(std::ios_base::hex, std::ios_base::basefield);
    b.copyfmt(a);
    return ((b.flags() & std::ios_base::basefield) == std::ios_base::hex) ? 0 : 1;
}
