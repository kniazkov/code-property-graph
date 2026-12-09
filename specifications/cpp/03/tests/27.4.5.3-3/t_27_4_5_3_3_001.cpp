#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::hex(os);
    return ((os.flags() & std::ios_base::basefield) == std::ios_base::hex) ? 0 : 1;
}
