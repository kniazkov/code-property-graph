struct Resource {
    ~Resource() { }
};

Resource& instance() {
    static Resource value;
    return value;
}

int main() {
    (void)instance();
    return 0;
}
