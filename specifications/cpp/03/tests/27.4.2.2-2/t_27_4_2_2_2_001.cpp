#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ios_base::fmtflags f = std::ios_base::hex | std::ios_base::showbase;
    os.flags(f);
    return (os.flags() == f) ? 0 : 1;
}
