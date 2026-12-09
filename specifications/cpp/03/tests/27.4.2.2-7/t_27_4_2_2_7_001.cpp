#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ios_base::fmtflags old = os.flags();
    std::ios_base::fmtflags ret = os.setf(std::ios_base::hex, std::ios_base::basefield);
    return (ret == old) ? 0 : 1;
}
