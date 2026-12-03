int f(char*) { return 0; }
void g() {
    extern int f(int);
    f("x");
}

int main() {
    return 0;
}
