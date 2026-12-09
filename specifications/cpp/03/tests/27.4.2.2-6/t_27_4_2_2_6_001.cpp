#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::hex, std::ios_base::basefield);
    return ((os.flags() & std::ios_base::basefield) == std::ios_base::hex) ? 0 : 1;
}
