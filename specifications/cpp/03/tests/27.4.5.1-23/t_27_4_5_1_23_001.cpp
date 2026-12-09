#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::uppercase);
    std::nouppercase(os);
    return ((os.flags() & std::ios_base::uppercase) == 0) ? 0 : 1;
}
