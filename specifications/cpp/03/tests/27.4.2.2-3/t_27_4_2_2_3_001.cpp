#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ios_base::fmtflags old = os.flags();
    std::ios_base::fmtflags ret = os.flags(std::ios_base::hex);
    return (ret == old) ? 0 : 1;
}
